package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderSupervisor;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;

import io.grpc.Channel;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerServer;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemovalState;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

/**
 * Syncs this device's folders without a command. It reads the folder list every poll interval and runs one
 * {@link FolderWorker} for each folder that is not paused and not being removed; a folder that is paused, being
 * removed or no longer listed stops being watched at once, and a resumed or added folder starts with a sync.
 */
public final class SyncAgent implements AutoCloseable {

    private final FolderRegistry registry;
    private final Path stateRoot;
    private final Channel channel;
    private final TDeviceCredentials credentials;
    private final AgentSettings settings;
    private final PrintStream out;
    private final PrintStream err;
    /** Null when this device gives nothing to other devices. */
    private final PeerServer peers;
    private final FolderSupervisor<FolderWorker> workers;
    private final CountDownLatch stopped = new CountDownLatch(1);
    private boolean registryWarned;

    /** An agent that downloads from other devices but gives them nothing. */
    public SyncAgent(FolderRegistry registry, Path stateRoot, Channel channel, TDeviceCredentials credentials,
                     AgentSettings settings, PrintStream out, PrintStream err) {
        this(registry, stateRoot, channel, credentials, settings, out, err, null);
    }

    /** @param peers gives this device's files to other devices while the agent runs; null to give nothing */
    public SyncAgent(FolderRegistry registry, Path stateRoot, Channel channel, TDeviceCredentials credentials,
                     AgentSettings settings, PrintStream out, PrintStream err, PeerServer peers) {
        this.registry = registry;
        this.stateRoot = stateRoot;
        this.channel = channel;
        this.credentials = credentials;
        this.settings = settings;
        this.out = out;
        this.err = err;
        this.peers = peers;
        this.workers = new FolderSupervisor<>("agent", settings.poll(), w -> reconcile());
    }

    /** Starts keeping the folders in sync. */
    public void start() {
        if (peers != null) {
            peers.start();
        }
        workers.start();
    }

    /** Reads the folder list again now instead of at the next poll. */
    public void refresh() {
        workers.refresh();
    }

    /** What the agent knows about each folder it keeps in sync, by name. */
    public List<FolderStatus> status() {
        return workers.running().stream().map(FolderWorker::status)
                .sorted(Comparator.comparing(FolderStatus::name, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    /** Starts stopping the agent and returns at once; {@link #awaitStop} returns when it has stopped. */
    public void requestStop() {
        Thread.ofVirtual().name("agent-stop").start(this::close);
    }

    /** Waits until the agent has stopped. */
    public void awaitStop() throws InterruptedException {
        stopped.await();
    }

    /** Stops giving files to other devices, then stops every folder and waits for syncs in progress to end. */
    @Override
    public void close() {
        if (peers != null) {
            peers.close();
        }
        workers.close();
        stopped.countDown();
    }

    /** Starts workers for folders that became active and stops those that did not stay so. */
    private void reconcile() {
        List<FolderRecord> records;
        try {
            records = registry.findAll();
            registryWarned = false;
        } catch (RuntimeException e) {
            if (!registryWarned) {
                err.println(ErrorCode.of(e, ErrorCode.STATE_FILE_UNREADABLE).in(
                        "could not read the folder list: " + e.getMessage()));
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
            FolderWorker existing = workers.get(record.id());
            if (existing != null) {
                existing.update(record);
            } else if (workers.add(record.id(), new FolderWorker(record, registry, stateRoot, channel, credentials,
                    settings, out, err, peers))) {
                out.println(record.name() + ": watching " + record.localPath());
            }
        }
        workers.retainOnly(wanted);
    }

    private boolean removing(FolderRecord record) {
        try {
            return FolderRemovalState.read(stateRoot, record.id()).isPresent();
        } catch (IOException e) {
            return true;
        }
    }
}
