package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;

import io.grpc.Channel;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemovalState;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

/**
 * Syncs this device's folders without a command. It reads the folder list every poll interval and runs one
 * {@link FolderWorker} for each folder that is not paused and not being removed; a folder that is paused, being
 * removed or no longer listed stops being watched at once, and a resumed or added folder starts with a sync.
 */
public final class SyncAgent implements AutoCloseable {

    private static final Duration STOP_WAIT = Duration.ofSeconds(10);

    private final FolderRegistry registry;
    private final Path stateRoot;
    private final Channel channel;
    private final TDeviceCredentials credentials;
    private final AgentSettings settings;
    private final PrintStream out;
    private final PrintStream err;
    private final Object wake = new Object();
    private final Map<String, FolderWorker> workers = new HashMap<>();
    private final CountDownLatch stopped = new CountDownLatch(1);
    private final Thread thread = new Thread(this::supervise, "agent");
    private volatile boolean closing;
    private boolean registryWarned;

    public SyncAgent(FolderRegistry registry, Path stateRoot, Channel channel, TDeviceCredentials credentials,
                     AgentSettings settings, PrintStream out, PrintStream err) {
        this.registry = registry;
        this.stateRoot = stateRoot;
        this.channel = channel;
        this.credentials = credentials;
        this.settings = settings;
        this.out = out;
        this.err = err;
        this.thread.setDaemon(true);
    }

    /** Starts keeping the folders in sync. */
    public void start() {
        thread.start();
    }

    /** Reads the folder list again now instead of at the next poll. */
    public void refresh() {
        synchronized (wake) {
            wake.notifyAll();
        }
    }

    /** What the agent knows about each folder it keeps in sync, by name. */
    public List<FolderStatus> status() {
        List<FolderWorker> running;
        synchronized (workers) {
            running = new ArrayList<>(workers.values());
        }
        return running.stream().map(FolderWorker::status)
                .sorted(java.util.Comparator.comparing(FolderStatus::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Starts stopping the agent and returns at once; {@link #awaitStop} returns when it has stopped. */
    public void requestStop() {
        Thread.ofVirtual().name("agent-stop").start(this::close);
    }

    /** Waits until the agent has stopped. */
    public void awaitStop() throws InterruptedException {
        stopped.await();
    }

    /** Stops every folder and waits for syncs in progress to end. */
    @Override
    public void close() {
        closing = true;
        refresh();
        try {
            thread.join(STOP_WAIT.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<FolderWorker> running;
        synchronized (workers) {
            running = new ArrayList<>(workers.values());
            workers.clear();
        }
        running.forEach(FolderWorker::stop);
        for (FolderWorker w : running) {
            try {
                w.join(STOP_WAIT);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        stopped.countDown();
    }

    private void supervise() {
        while (!closing) {
            reconcile();
            synchronized (wake) {
                if (closing) {
                    break;
                }
                try {
                    wake.wait(settings.poll().toMillis());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /** Starts workers for folders that became active and stops those that did not stay so. */
    private void reconcile() {
        List<FolderRecord> records;
        try {
            records = registry.findAll();
            registryWarned = false;
        } catch (RuntimeException e) {
            if (!registryWarned) {
                err.println("could not read the folder list: " + e.getMessage());
            }
            registryWarned = true;
            return;
        }
        Set<String> wanted = new HashSet<>();
        for (FolderRecord record : records) {
            if (!record.enabled() || removing(record)) {
                continue;
            }
            wanted.add(record.id());
            synchronized (workers) {
                FolderWorker existing = workers.get(record.id());
                if (existing != null) {
                    existing.update(record);
                } else if (!closing) {
                    FolderWorker worker = new FolderWorker(record, registry, stateRoot, channel, credentials,
                            settings, out, err);
                    workers.put(record.id(), worker);
                    out.println(record.name() + ": watching " + record.localPath());
                    worker.start();
                }
            }
        }
        List<FolderWorker> dropped = new ArrayList<>();
        synchronized (workers) {
            workers.entrySet().removeIf(e -> {
                if (wanted.contains(e.getKey())) {
                    return false;
                }
                dropped.add(e.getValue());
                return true;
            });
        }
        dropped.forEach(FolderWorker::stop);
    }

    private boolean removing(FolderRecord record) {
        try {
            return FolderRemovalState.read(stateRoot, record.id()).isPresent();
        } catch (IOException e) {
            return true;
        }
    }
}
