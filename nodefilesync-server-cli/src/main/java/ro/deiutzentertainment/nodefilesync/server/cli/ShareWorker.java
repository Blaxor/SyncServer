package ro.deiutzentertainment.nodefilesync.server.cli;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderSchedule;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.core.watch.NotReadyFiles;
import ro.deiutzentertainment.nodefilesync.core.watch.WatchKeeper;
import ro.deiutzentertainment.nodefilesync.core.watch.WatchedFolderWorker;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;
import ro.deiutzentertainment.nodefilesync.server.ServerDevice;
import ro.deiutzentertainment.nodefilesync.server.ServerState;

import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps one share's folder on the server in sync as a device: it watches the folder, looks at it once no change
 * has come for the send delay, looks again every rescan interval and when a deletion hold or a retry ends, and
 * repairs a watch that broke at every check interval. Folders that cannot be watched are found by the rescan.
 */
final class ShareWorker extends WatchedFolderWorker {

    private final String folderId;
    private final String name;
    private final ServerState state;
    private final ServerDevice device;
    private final AgentSettings settings;
    private final PrintStream out;
    private final PrintStream err;
    private final NotReadyFiles notReady = new NotReadyFiles();
    private final Set<String> changedPaths = new HashSet<>();

    private boolean looking;
    private boolean retrying;
    private String problem = "";
    private String lastPrinted = "";
    private Instant lastLook;

    ShareWorker(TServerFolder share, ServerState state, ServerDevice device, AgentSettings settings,
                Duration sendDelay, PrintStream out, PrintStream err) {
        super("share-" + share.getName(), new FolderSchedule(sendDelay, settings.versionCheck(), settings.rescan(),
                Instant.now()), new WatchKeeper(share.getName(), out, err));
        this.folderId = share.getFolderId();
        this.name = share.getName();
        this.state = state;
        this.device = device;
        this.settings = settings;
        this.out = out;
        this.err = err;
    }

    String folderId() {
        return folderId;
    }

    FolderStatus status() {
        synchronized (lock) {
            Instant now = Instant.now();
            String text = looking ? "syncing" : schedule.hasChange() ? "changing" : retrying ? "retrying" : "idle";
            return new FolderStatus(name, text, notReady.all(), notReady.changing(now, settings.changingAfter()),
                    List.of(), List.of(), problem, watch.watching(), lastLook);
        }
    }

    @Override
    protected void check() {
        state.folder(folderId).ifPresent(f -> watch.ensure(Path.of(f.getPath()), this::onChange));
        synchronized (lock) {
            schedule.checked(Instant.now(), false);
        }
    }

    @Override
    protected void sync() {
        Optional<TServerFolder> share = state.folder(folderId);
        if (share.isEmpty()) {
            stop();
            return;
        }
        watch.ensure(Path.of(share.get().getPath()), this::onChange);
        synchronized (lock) {
            boolean nothingNew = onlyOwnWritesChanged();
            schedule.syncStarted();
            changedPaths.clear();
            if (nothingNew) {
                return;
            }
            looking = true;
        }
        ServerDevice.Outcome outcome;
        try {
            outcome = device.look(folderId);
        } catch (RuntimeException e) {
            outcome = ServerDevice.Outcome.problem(ErrorCode.of(e, ErrorCode.SHARE_CHANGES_NOT_TAKEN),
                    "could not look at the folder: " + e.getMessage());
        }
        Thread.interrupted();
        report(outcome);
        if (outcome.held() > 0) {
            try {
                hold(settings.deletionHold());
            } catch (InterruptedException e) {
                return;
            }
            synchronized (lock) {
                schedule.syncNow();
            }
        }
    }

    /**
     * True when the only reason for this look is changes, all of them to paths the server itself just wrote
     * for a device's push, so the folder holds nothing new to send.
     */
    private boolean onlyOwnWritesChanged() {
        if (changedPaths.isEmpty() || !schedule.onlyChangeDue(Instant.now())) {
            return false;
        }
        for (String path : changedPaths) {
            if (!device.isOwnWrite(folderId, path)) {
                return false;
            }
        }
        return true;
    }

    private void report(ServerDevice.Outcome o) {
        synchronized (lock) {
            Instant now = Instant.now();
            looking = false;
            if (!o.problem().isEmpty()) {
                problem = o.problem();
                retrying = true;
                schedule.failed(now);
                if (!problem.equals(lastPrinted)) {
                    lastPrinted = problem;
                    err.println(name + ": " + problem);
                }
                return;
            }
            problem = "";
            lastPrinted = "";
            notReady.update(Set.copyOf(o.notReady()), now);
            lastLook = now;
            retrying = !o.notReady().isEmpty();
            if (o.held() == 0) {
                schedule.syncFinished(now, retrying);
            }
        }
        if (o.sent() > 0 || o.deleted() > 0) {
            out.println(name + ": sent " + o.sent() + " changes and " + o.deleted()
                    + " deletions made in the server's folder");
        }
        if (o.held() > 0) {
            out.println(name + ": holding " + o.held() + " deletions for " + settings.deletionHold().toSeconds()
                    + " s; they are sent if no further deletion appears");
        }
        o.refused().forEach(r -> err.println(name + ": " + r.relativePath() + " is not shared: " + r.reason()));
        if (!o.deletionsStopped().isEmpty()) {
            err.println(name + ": " + o.deletionsStopped());
        }
    }

    private void onChange(String relative) {
        if (stopped()) {
            return;
        }
        synchronized (lock) {
            changedPaths.add(relative);
            schedule.changed(Instant.now());
            lock.notifyAll();
        }
    }
}
