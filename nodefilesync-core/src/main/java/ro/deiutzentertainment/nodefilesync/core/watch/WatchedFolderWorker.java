package ro.deiutzentertainment.nodefilesync.core.watch;

import java.time.Duration;
import java.time.Instant;

/**
 * The thread that keeps one folder in sync: it asks the schedule what is due, waits until something is, and
 * calls {@link #check} or {@link #sync}. A subclass says what a check and a sync do.
 */
public abstract class WatchedFolderWorker implements Runnable {

    private static final Duration LONGEST_WAIT = Duration.ofSeconds(30);
    private static final Duration HOLD_SLICE = Duration.ofMillis(500);

    /** Guards the worker's state; waiting on it ends when something changes or the worker stops. */
    protected final Object lock = new Object();
    protected final FolderSchedule schedule;
    protected final WatchKeeper watch;
    private final Thread thread;
    private volatile boolean stopped;

    protected WatchedFolderWorker(String threadName, FolderSchedule schedule, WatchKeeper watch) {
        this.schedule = schedule;
        this.watch = watch;
        this.thread = new Thread(this, threadName);
        this.thread.setDaemon(true);
    }

    /** Compares the server version, or repairs the watch, when a check is due. */
    protected abstract void check();

    /** Looks at the whole folder and sends or takes what changed. */
    protected abstract void sync();

    public final void start() {
        thread.start();
    }

    /** Stops watching; a deletion hold in progress ends at once. */
    public void stop() {
        stopped = true;
        synchronized (lock) {
            lock.notifyAll();
        }
        watch.close();
    }

    public final boolean join(Duration time) throws InterruptedException {
        thread.join(time.toMillis());
        return !thread.isAlive();
    }

    protected final boolean stopped() {
        return stopped;
    }

    @Override
    public final void run() {
        try {
            while (!stopped) {
                FolderSchedule.Due due;
                synchronized (lock) {
                    due = schedule.due(Instant.now());
                    if (due == FolderSchedule.Due.NONE) {
                        lock.wait(waitMillis());
                        continue;
                    }
                }
                if (due == FolderSchedule.Due.CHECK) {
                    check();
                } else {
                    sync();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            watch.close();
        }
    }

    private long waitMillis() {
        long until = Duration.between(Instant.now(), schedule.nextWake()).toMillis();
        return Math.max(1, Math.min(until, LONGEST_WAIT.toMillis()));
    }

    /** True while the folder should keep being synced; a hold ends as soon as this is false. */
    protected boolean wanted() {
        return !stopped;
    }

    /** Waits out a deletion hold, ending at once when the folder is no longer wanted. */
    protected final void hold(Duration time) throws InterruptedException {
        long end = System.nanoTime() + time.toNanos();
        while (true) {
            if (!wanted()) {
                throw new InterruptedException("the folder is no longer synced");
            }
            long left = end - System.nanoTime();
            if (left <= 0) {
                return;
            }
            Thread.sleep(Math.min(HOLD_SLICE.toMillis(), Math.max(1, left / 1_000_000)));
        }
    }
}
