package ro.deiutzentertainment.nodefilesync.server.cli;

import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderSchedule;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderWatcher;
import ro.deiutzentertainment.nodefilesync.core.watch.NotReadyFiles;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;
import ro.deiutzentertainment.nodefilesync.server.ServerDevice;
import ro.deiutzentertainment.nodefilesync.server.ServerState;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Keeps one share's folder on the server in sync as a device: it watches the folder, looks at it once no change
 * has come for the send delay, looks again every rescan interval and when a deletion hold or a retry ends, and
 * repairs a watch that broke at every check interval. Folders that cannot be watched are found by the rescan.
 */
final class ShareWorker implements Runnable {

    private static final Duration LONGEST_WAIT = Duration.ofSeconds(30);
    private static final Duration HOLD_SLICE = Duration.ofMillis(500);

    private final String folderId;
    private final String name;
    private final ServerState state;
    private final ServerDevice device;
    private final AgentSettings settings;
    private final Duration sendDelay;
    private final PrintStream out;
    private final PrintStream err;
    private final Clock clock = Clock.systemUTC();
    private final Object lock = new Object();
    private final NotReadyFiles notReady = new NotReadyFiles();
    private final FolderSchedule schedule;
    private final Thread thread;

    private volatile boolean stopped;
    private FolderWatcher watcher;
    private boolean watchWarned;
    private boolean looking;
    private boolean retrying;
    private String problem = "";
    private String lastPrinted = "";
    private Instant lastLook;

    ShareWorker(TServerFolder share, ServerState state, ServerDevice device, AgentSettings settings,
                Duration sendDelay, PrintStream out, PrintStream err) {
        this.sendDelay = sendDelay;
        this.folderId = share.getFolderId();
        this.name = share.getName();
        this.state = state;
        this.device = device;
        this.settings = settings;
        this.out = out;
        this.err = err;
        this.schedule = new FolderSchedule(sendDelay, settings.versionCheck(),
                settings.rescan(), Instant.now(clock));
        this.thread = new Thread(this, "share-" + name);
        this.thread.setDaemon(true);
    }

    void start() {
        thread.start();
    }

    /** Stops watching; a deletion hold in progress ends at once. */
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
            String text = looking ? "syncing" : schedule.hasChange() ? "changing" : retrying ? "retrying" : "idle";
            return new FolderStatus(name, text, notReady.all(), notReady.changing(now, settings.changingAfter()),
                    List.of(), problem, watcher != null, lastLook);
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
                    look();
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
        state.folder(folderId).ifPresent(f -> ensureWatching(Path.of(f.getPath())));
        synchronized (lock) {
            schedule.checked(Instant.now(clock), false);
        }
    }

    private void look() {
        Optional<TServerFolder> share = state.folder(folderId);
        if (share.isEmpty()) {
            stopped = true;
            return;
        }
        ensureWatching(Path.of(share.get().getPath()));
        synchronized (lock) {
            schedule.syncStarted();
            looking = true;
        }
        ServerDevice.Outcome outcome;
        try {
            outcome = device.look(folderId);
        } catch (RuntimeException e) {
            outcome = new ServerDevice.Outcome(0, 0, 0, List.of(), List.of(), "",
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

    private void report(ServerDevice.Outcome o) {
        synchronized (lock) {
            Instant now = Instant.now(clock);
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

    /** Waits out a deletion hold, ending at once when the worker stops. */
    private void hold(Duration time) throws InterruptedException {
        long end = System.nanoTime() + time.toNanos();
        while (!stopped) {
            long left = end - System.nanoTime();
            if (left <= 0) {
                return;
            }
            Thread.sleep(Math.min(HOLD_SLICE.toMillis(), Math.max(1, left / 1_000_000)));
        }
        throw new InterruptedException("the share is no longer watched");
    }

    private void onChange(String relative) {
        if (stopped) {
            return;
        }
        synchronized (lock) {
            schedule.changed(Instant.now(clock));
            lock.notifyAll();
        }
    }

    private void ensureWatching(Path root) {
        synchronized (lock) {
            if (watcher != null && !watcher.broken()) {
                return;
            }
        }
        closeWatcher();
        try {
            FolderWatcher started = FolderWatcher.start(root, this::onChange);
            synchronized (lock) {
                watcher = started;
            }
            if (watchWarned) {
                out.println(name + ": watching again");
            }
            watchWarned = false;
        } catch (IOException | RuntimeException e) {
            if (!watchWarned) {
                err.println(name + ": cannot watch " + root + " (" + e.getMessage()
                        + "); changes are found by the rescan");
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
}
