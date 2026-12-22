package ro.deiutzentertainment.nodefilesync.core.watch;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Runs one worker for each folder that should be kept in sync. Every poll interval it calls the owner's
 * {@code reconcile}, which reads which folders are wanted and uses {@link #get}, {@link #add} and
 * {@link #retainOnly} to start and stop workers. A worker that is no longer wanted stops at once.
 */
public final class FolderSupervisor<W extends WatchedFolderWorker> implements AutoCloseable {

    private static final Duration STOP_WAIT = Duration.ofSeconds(10);

    private final Duration poll;
    private final Consumer<FolderSupervisor<W>> reconcile;
    private final Object wake = new Object();
    private final Map<String, W> workers = new HashMap<>();
    private final Thread thread;
    private volatile boolean closing;

    public FolderSupervisor(String threadName, Duration poll, Consumer<FolderSupervisor<W>> reconcile) {
        this.poll = poll;
        this.reconcile = reconcile;
        this.thread = new Thread(this::supervise, threadName);
        this.thread.setDaemon(true);
    }

    public void start() {
        thread.start();
    }

    /** Reads the folder list again now instead of at the next poll. */
    public void refresh() {
        synchronized (wake) {
            wake.notifyAll();
        }
    }

    /** The running workers. */
    public List<W> running() {
        synchronized (workers) {
            return new ArrayList<>(workers.values());
        }
    }

    public W get(String folderId) {
        synchronized (workers) {
            return workers.get(folderId);
        }
    }

    /** Starts the worker unless the supervisor is closing; returns whether it was started. */
    public boolean add(String folderId, W worker) {
        synchronized (workers) {
            if (closing) {
                return false;
            }
            workers.put(folderId, worker);
        }
        worker.start();
        return true;
    }

    /** Stops the workers of folders that are not in the set. */
    public void retainOnly(Set<String> wanted) {
        List<W> dropped = new ArrayList<>();
        synchronized (workers) {
            workers.entrySet().removeIf(e -> {
                if (wanted.contains(e.getKey())) {
                    return false;
                }
                dropped.add(e.getValue());
                return true;
            });
        }
        dropped.forEach(WatchedFolderWorker::stop);
    }

    /** Stops every worker and waits for the ones busy with a sync to end. */
    @Override
    public void close() {
        closing = true;
        refresh();
        try {
            thread.join(STOP_WAIT.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<W> stopping;
        synchronized (workers) {
            stopping = new ArrayList<>(workers.values());
            workers.clear();
        }
        stopping.forEach(WatchedFolderWorker::stop);
        for (W w : stopping) {
            try {
                w.join(STOP_WAIT);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void supervise() {
        while (!closing) {
            reconcile.accept(this);
            synchronized (wake) {
                if (closing) {
                    break;
                }
                try {
                    wake.wait(poll.toMillis());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }
}
