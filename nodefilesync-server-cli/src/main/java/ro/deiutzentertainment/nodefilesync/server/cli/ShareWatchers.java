package ro.deiutzentertainment.nodefilesync.server.cli;

import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;
import ro.deiutzentertainment.nodefilesync.server.ServerDevice;
import ro.deiutzentertainment.nodefilesync.server.ServerState;

import java.io.PrintStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs one {@link ShareWorker} for each share that is not paused, so edits made directly in the shares' folders
 * on the server reach the devices without a command. It reads the share list every poll interval: a share that
 * is paused or ended stops being watched, and a new or resumed share starts with a look at its folder.
 */
final class ShareWatchers implements AutoCloseable {

    private static final Duration STOP_WAIT = Duration.ofSeconds(10);

    private final ServerState state;
    private final ServerDevice device;
    private final AgentSettings settings;
    private final Duration sendDelay;
    private final PrintStream out;
    private final PrintStream err;
    private final Object wake = new Object();
    private final Map<String, ShareWorker> workers = new HashMap<>();
    private final Thread thread = new Thread(this::supervise, "share-watchers");
    private volatile boolean closing;

    ShareWatchers(ServerState state, ServerDevice device, AgentSettings settings, Duration sendDelay,
                  PrintStream out, PrintStream err) {
        this.sendDelay = sendDelay;
        this.state = state;
        this.device = device;
        this.settings = settings;
        this.out = out;
        this.err = err;
        this.thread.setDaemon(true);
    }

    void start() {
        thread.start();
    }

    /** Reads the share list and the paused shares again now instead of at the next poll. */
    void refresh() {
        synchronized (wake) {
            wake.notifyAll();
        }
    }

    /** What the server knows about each share's folder: a paused share shows as {@code paused}. */
    List<FolderStatus> status() {
        Map<String, FolderStatus> running = new HashMap<>();
        synchronized (workers) {
            workers.forEach((id, w) -> running.put(id, w.status()));
        }
        List<FolderStatus> all = new ArrayList<>();
        for (TServerFolder share : state.folders()) {
            FolderStatus s = running.get(share.getFolderId());
            all.add(s != null ? s : new FolderStatus(share.getName(), state.watchPaused(share.getFolderId())
                    ? "paused" : "starting", List.of(), List.of(), List.of(), "", false, null));
        }
        all.sort(Comparator.comparing(FolderStatus::name, String.CASE_INSENSITIVE_ORDER));
        return all;
    }

    @Override
    public void close() {
        closing = true;
        refresh();
        try {
            thread.join(STOP_WAIT.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        List<ShareWorker> running;
        synchronized (workers) {
            running = new ArrayList<>(workers.values());
            workers.clear();
        }
        running.forEach(ShareWorker::stop);
        for (ShareWorker w : running) {
            try {
                w.join(STOP_WAIT);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void supervise() {
        while (!closing) {
            try {
                reconcile();
            } catch (RuntimeException e) {
                err.println("could not read the share list: " + e.getMessage());
            }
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

    private void reconcile() {
        Set<String> wanted = new HashSet<>();
        for (TServerFolder share : state.folders()) {
            if (state.watchPaused(share.getFolderId())) {
                continue;
            }
            wanted.add(share.getFolderId());
            synchronized (workers) {
                if (!workers.containsKey(share.getFolderId()) && !closing) {
                    ShareWorker worker = new ShareWorker(share, state, device, settings, sendDelay, out, err);
                    workers.put(share.getFolderId(), worker);
                    out.println(share.getName() + ": watching " + share.getPath());
                    worker.start();
                }
            }
        }
        List<ShareWorker> dropped = new ArrayList<>();
        synchronized (workers) {
            workers.entrySet().removeIf(e -> {
                if (wanted.contains(e.getKey())) {
                    return false;
                }
                dropped.add(e.getValue());
                return true;
            });
        }
        dropped.forEach(ShareWorker::stop);
    }
}
