package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderSchedule;
import ro.deiutzentertainment.nodefilesync.core.watch.NotReadyFiles;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderWatcher;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;

import io.grpc.Channel;
import io.grpc.StatusRuntimeException;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderLeave;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemovalState;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderSync;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Keeps one folder in sync while the agent runs: it watches the folder, sends changes once the send delay has
 * passed without further writes, compares the server version every check interval, syncs the whole folder every
 * rescan interval and tries again, with growing waits, when the server cannot be reached or files are not ready.
 * The sync's own writes are not taken for changes.
 */
final class FolderWorker implements Runnable {

    private static final Duration LONGEST_WAIT = Duration.ofSeconds(30);
    private static final Duration HOLD_SLICE = Duration.ofMillis(500);

    private final FolderRegistry registry;
    private final Path stateRoot;
    private final AgentSettings settings;
    private final PrintStream out;
    private final PrintStream err;
    private final Clock clock = Clock.systemUTC();
    private final String folderId;
    private final String name;
    private final String address;
    private final FolderSync sync;
    private final OwnWrites own;
    private final NotReadyFiles notReady = new NotReadyFiles();
    private final Object lock = new Object();
    private final Set<String> duringSync = new LinkedHashSet<>();
    private final FolderSchedule schedule;
    private final Thread thread;

    private volatile FolderRecord folder;
    private volatile ExcludeMatcher excludes;
    private volatile boolean stopped;
    private boolean syncing;
    private FolderWatcher watcher;
    private boolean watchWarned;
    private String problem = "";
    private String lastPrinted = "";
    private List<String> waiting = List.of();
    private boolean retrying;
    private Instant lastSync;

    FolderWorker(FolderRecord folder, FolderRegistry registry, Path stateRoot, Channel channel,
                 TDeviceCredentials credentials, AgentSettings settings, PrintStream out, PrintStream err) {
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
        this.schedule = new FolderSchedule(folder.sendDelay(), settings.versionCheck(), settings.rescan(),
                Instant.now(clock));
        this.sync = new FolderSync(channel, credentials, stateRoot, settings.deletionHold(), this::hold);
        this.thread = new Thread(this, "folder-" + name);
        this.thread.setDaemon(true);
    }

    void start() {
        thread.start();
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

    /** Stops watching and syncing; a deletion hold in progress ends at once. */
    void stop() {
        stopped = true;
        synchronized (lock) {
            lock.notifyAll();
        }
        closeWatcher();
    }

    boolean join(Duration time) throws InterruptedException {
        thread.join(time.toMillis());
        return !thread.isAlive();
    }

    FolderStatus status() {
        synchronized (lock) {
            Instant now = Instant.now(clock);
            String state = syncing ? "syncing" : schedule.hasChange() ? "changing" : retrying ? "retrying" : "idle";
            return new FolderStatus(name, state, notReady.all(), notReady.changing(now, settings.changingAfter()),
                    waiting, problem, watcher != null, lastSync);
        }
    }

    @Override
    public void run() {
        try {
            while (!stopped) {
                FolderSchedule.Due due;
                synchronized (lock) {
                    due = schedule.due(Instant.now(clock));
                    if (due == FolderSchedule.Due.NONE) {
                        lock.wait(waitMillis());
                        continue;
                    }
                }
                if (due == FolderSchedule.Due.CHECK) {
                    check();
                } else {
                    syncOnce();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            closeWatcher();
        }
    }

    private long waitMillis() {
        long until = Duration.between(Instant.now(clock), schedule.nextWake()).toMillis();
        return Math.max(1, Math.min(until, LONGEST_WAIT.toMillis()));
    }

    private void check() {
        try {
            boolean differs = sync.serverVersion(folderId) != sync.syncedVersion(folderId);
            synchronized (lock) {
                schedule.checked(Instant.now(clock), differs);
                clearProblem();
            }
        } catch (Exception e) {
            failed(e);
        }
    }

    private void syncOnce() {
        FolderRecord current = folder;
        ensureWatching(current);
        synchronized (lock) {
            schedule.syncStarted();
            syncing = true;
            duringSync.clear();
        }
        FolderSync.Outcome outcome = null;
        Exception failure = null;
        try {
            outcome = sync.sync(current, progress());
        } catch (Exception e) {
            failure = e;
        }
        Thread.interrupted();
        synchronized (lock) {
            syncing = false;
            for (String path : duringSync) {
                if (path.isEmpty() || !own.isOwn(path)) {
                    schedule.changed(Instant.now(clock));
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
            Instant now = Instant.now(clock);
            notReady.update(Set.copyOf(o.notReady()), now);
            lastSync = now;
            waiting = o.waiting();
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
        if (stopped) {
            return;
        }
        if (!active()) {
            synchronized (lock) {
                schedule.failed(Instant.now(clock));
            }
            return;
        }
        if (e instanceof FolderSync.ShareEndedException ended) {
            out.println(name + ": " + ended.getMessage() + " (files at " + folder.localPath() + ")");
            try {
                FolderLeave.dropLocal(folder, registry, stateRoot);
            } catch (IOException io) {
                err.println(name + ": could not finish leaving the ended share: " + io.getMessage());
            }
            stop();
            return;
        }
        String message = e instanceof StatusRuntimeException s ? SyncRunner.describe(s, address)
                : e instanceof FolderSync.SyncException ? e.getMessage()
                : "sync failed: " + e.getMessage();
        synchronized (lock) {
            problem = message;
            retrying = true;
            schedule.failed(Instant.now(clock));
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
        };
    }

    /** Waits out a deletion hold, ending at once when the agent stops or the folder is paused or being removed. */
    private void hold(Duration time) throws InterruptedException {
        long end = System.nanoTime() + time.toNanos();
        while (true) {
            if (stopped || !active()) {
                throw new InterruptedException("the folder is no longer synced");
            }
            long left = end - System.nanoTime();
            if (left <= 0) {
                return;
            }
            Thread.sleep(Math.min(HOLD_SLICE.toMillis(), Math.max(1, left / 1_000_000)));
        }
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
        if (stopped || (!relative.isEmpty() && excluded(relative))) {
            return;
        }
        synchronized (lock) {
            if (syncing) {
                duringSync.add(relative);
            } else if (relative.isEmpty() || !own.isOwn(relative)) {
                schedule.changed(Instant.now(clock));
                lock.notifyAll();
            }
        }
    }

    private boolean excluded(String relative) {
        Path path = folder.localPath().resolve(relative);
        return excludes.isExcluded(relative, Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS),
                Files.isSymbolicLink(path));
    }

    private void ensureWatching(FolderRecord current) {
        synchronized (lock) {
            if (watcher != null && !watcher.broken()) {
                return;
            }
        }
        closeWatcher();
        try {
            FolderWatcher started = FolderWatcher.start(current.localPath(), this::onChange);
            synchronized (lock) {
                watcher = started;
            }
            if (watchWarned) {
                out.println(name + ": watching again");
            }
            watchWarned = false;
        } catch (IOException | RuntimeException e) {
            if (!watchWarned) {
                err.println(name + ": cannot watch " + current.localPath() + " (" + e.getMessage()
                        + "); changes are found by the checks and the rescan");
            }
            watchWarned = true;
        }
    }

    private void closeWatcher() {
        FolderWatcher old;
        synchronized (lock) {
            old = watcher;
            watcher = null;
        }
        if (old != null) {
            old.close();
        }
    }

    private static ExcludeMatcher compile(FolderRecord folder) {
        return ExcludeMatcher.compile(folder.excludes(), CaseSensitivity.forCurrentOs());
    }
}
