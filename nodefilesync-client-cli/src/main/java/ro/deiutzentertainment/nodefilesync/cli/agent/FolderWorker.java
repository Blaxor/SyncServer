package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderSchedule;
import ro.deiutzentertainment.nodefilesync.core.watch.NotReadyFiles;
import ro.deiutzentertainment.nodefilesync.core.watch.WatchKeeper;
import ro.deiutzentertainment.nodefilesync.core.watch.WatchedFolderWorker;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;

import io.grpc.Channel;
import io.grpc.StatusRuntimeException;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerServer;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderLeave;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemovalState;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderSync;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps one folder in sync while the agent runs: it watches the folder, sends changes once the send delay has
 * passed without further writes, compares the server version every check interval, syncs the whole folder every
 * rescan interval and tries again, with growing waits, when the server cannot be reached or files are not ready.
 * The sync's own writes are not taken for changes. Until it stops, other devices can download the folder's files
 * from this one.
 */
final class FolderWorker extends WatchedFolderWorker {

    private final FolderRegistry registry;
    private final Path stateRoot;
    private final AgentSettings settings;
    private final PrintStream out;
    private final PrintStream err;
    private final String folderId;
    private final String name;
    private final String address;
    private final FolderSync syncer;
    private final OwnWrites own;
    private final HeldChunks chunks = new HeldChunks(this::rescan);
    /** Null when this device gives nothing to other devices. */
    private final PeerServer peers;
    private final NotReadyFiles notReady = new NotReadyFiles();
    private final Set<String> duringSync = new LinkedHashSet<>();

    private volatile FolderRecord folder;
    private volatile ExcludeMatcher excludes;
    private boolean syncing;
    private String problem = "";
    private String lastPrinted = "";
    private List<String> waiting = List.of();
    private List<String> skippedDevices = List.of();
    private boolean retrying;
    private Instant lastSync;

    FolderWorker(FolderRecord folder, FolderRegistry registry, Path stateRoot, Channel channel,
                 TDeviceCredentials credentials, AgentSettings settings, PrintStream out, PrintStream err,
                 PeerServer peers) {
        super("folder-" + folder.name(), new FolderSchedule(folder.sendDelay(), settings.versionCheck(),
                settings.rescan(), Instant.now()), new WatchKeeper(folder.name(), out, err));
        this.folder = folder;
        this.folderId = folder.id();
        this.name = folder.name();
        this.address = credentials.getServerAddress();
        this.registry = registry;
        this.stateRoot = stateRoot;
        this.settings = settings;
        this.out = out;
        this.err = err;
        this.excludes = compile(folder);
        this.own = new OwnWrites(folder.localPath());
        this.syncer = new FolderSync(channel, credentials, stateRoot, settings.deletionHold(), this::hold);
        this.peers = peers;
        if (peers != null) {
            peers.serve(folderId, chunks);
        }
    }

    @Override
    public void stop() {
        if (peers != null) {
            peers.stopServing(folderId, chunks);
        }
        super.stop();
    }

    /** Looks at the whole folder again now, because a file was found changed when another device asked for it. */
    private void rescan() {
        synchronized (lock) {
            schedule.syncNow();
            lock.notifyAll();
        }
    }

    /** Takes a changed record of the folder: another send delay or other excludes. */
    void update(FolderRecord changed) {
        synchronized (lock) {
            if (!changed.excludes().equals(folder.excludes())) {
                excludes = compile(changed);
                schedule.syncNow();
            }
            folder = changed;
            schedule.sendDelay(changed.sendDelay());
            lock.notifyAll();
        }
    }

    FolderStatus status() {
        synchronized (lock) {
            Instant now = Instant.now();
            String state = syncing ? "syncing" : schedule.hasChange() ? "changing" : retrying ? "retrying" : "idle";
            return new FolderStatus(name, state, notReady.all(), notReady.changing(now, settings.changingAfter()),
                    waiting, skippedDevices, problem, watch.watching(), lastSync);
        }
    }

    @Override
    protected void check() {
        try {
            boolean differs = syncer.serverVersion(folderId) != syncer.syncedVersion(folderId);
            synchronized (lock) {
                schedule.checked(Instant.now(), differs);
                clearProblem();
            }
        } catch (Exception e) {
            failed(e);
        }
    }

    @Override
    protected void sync() {
        FolderRecord current = folder;
        watch.ensure(current.localPath(), this::onChange);
        synchronized (lock) {
            schedule.syncStarted();
            syncing = true;
            duringSync.clear();
        }
        FolderSync.Outcome outcome = null;
        Exception failure = null;
        try {
            outcome = syncer.sync(current, progress(), chunks);
        } catch (Exception e) {
            failure = e;
        }
        Thread.interrupted();
        synchronized (lock) {
            syncing = false;
            for (String path : duringSync) {
                if (path.isEmpty() || !own.isOwn(path)) {
                    schedule.changed(Instant.now());
                }
            }
            duringSync.clear();
        }
        if (outcome != null) {
            finished(outcome);
        } else {
            failed(failure);
        }
    }

    private void finished(FolderSync.Outcome o) {
        synchronized (lock) {
            Instant now = Instant.now();
            notReady.update(Set.copyOf(o.notReady()), now);
            lastSync = now;
            waiting = o.waiting();
            skippedDevices = o.skippedDevices();
            boolean unfinished = !o.notReady().isEmpty() || !o.waiting().isEmpty() || o.pausedForSpace();
            retrying = unfinished;
            schedule.syncFinished(now, unfinished);
            clearProblem();
        }
        SyncRunner.report(name, o, out, false);
        for (String path : status().changing()) {
            out.println(name + ": changing: " + path + " (not ready for " + settings.changingAfter().toMinutes()
                    + " minutes or more)");
        }
    }

    /** Remembers why a sync or check failed and schedules the next try; a share that ended ends the worker. */
    private void failed(Exception e) {
        if (stopped()) {
            return;
        }
        if (!active()) {
            synchronized (lock) {
                schedule.failed(Instant.now());
            }
            return;
        }
        if (e instanceof FolderSync.ShareEndedException ended) {
            out.println(ended.code().in(name + ": " + ended.getMessage() + " (files at " + folder.localPath() + ")"));
            try {
                FolderLeave.dropLocal(folder, registry, stateRoot);
            } catch (IOException io) {
                err.println(ErrorCode.LEAVE_NOT_FINISHED.in(
                        name + ": could not finish leaving the ended share: " + io.getMessage()));
            }
            stop();
            return;
        }
        String message = e instanceof StatusRuntimeException s ? SyncRunner.describe(s, address)
                : e instanceof FolderSync.SyncException sync ? sync.code().in(e.getMessage())
                : ErrorCode.of(e, ErrorCode.SYNC_FAILED).in("sync failed: " + e.getMessage());
        synchronized (lock) {
            problem = message;
            retrying = true;
            schedule.failed(Instant.now());
        }
        if (!message.equals(lastPrinted)) {
            lastPrinted = message;
            err.println(name + ": " + message);
        }
    }

    private void clearProblem() {
        if (!problem.isEmpty()) {
            out.println(name + ": back in contact; syncing again");
        }
        problem = "";
        lastPrinted = "";
        if (waiting.isEmpty() && notReady.all().isEmpty()) {
            retrying = false;
        }
    }

    private FolderSync.Progress progress() {
        return new FolderSync.Progress() {
            @Override
            public void transferred(long doneBytes, long totalBytes) {
            }

            @Override
            public void holding(int deletions, Duration hold) {
                out.println(name + ": holding " + deletions + " deletions for " + hold.toSeconds()
                        + " s; they are sent if no further deletion appears");
            }

            @Override
            public void wrote(String relativePath) {
                own.wrote(relativePath);
            }

            @Override
            public void deleted(String relativePath, String byDevice) {
                out.println(name + ": deleted " + relativePath + " (" + SyncRunner.deletedBy(byDevice) + ")");
            }

            @Override
            public void removedLeftovers(int files, long bytes) {
                out.println(SyncRunner.leftoversRemoved(name, files, bytes));
            }
        };
    }

    /** The hold ends when the agent stops or the folder is paused or being removed. */
    @Override
    protected boolean wanted() {
        return !stopped() && active();
    }

    /** True while the folder is still registered, not paused and not being removed. */
    boolean active() {
        try {
            return registry.findById(folderId).map(FolderRecord::enabled).orElse(false)
                    && FolderRemovalState.read(stateRoot, folderId).isEmpty();
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    private void onChange(String relative) {
        if (stopped() || (!relative.isEmpty() && excluded(relative))) {
            return;
        }
        synchronized (lock) {
            if (syncing) {
                duringSync.add(relative);
            } else if (relative.isEmpty() || !own.isOwn(relative)) {
                schedule.changed(Instant.now());
                lock.notifyAll();
            }
        }
    }

    private boolean excluded(String relative) {
        Path path = folder.localPath().resolve(relative);
        return excludes.isExcluded(relative, Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS),
                Files.isSymbolicLink(path));
    }

    private static ExcludeMatcher compile(FolderRecord folder) {
        return ExcludeMatcher.compile(folder.excludes(), CaseSensitivity.forCurrentOs());
    }
}
