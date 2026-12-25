package ro.deiutzentertainment.nodefilesync.server.cli;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderSupervisor;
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

    private final ServerState state;
    private final ServerDevice device;
    private final AgentSettings settings;
    private final Duration sendDelay;
    private final PrintStream out;
    private final PrintStream err;
    private final FolderSupervisor<ShareWorker> workers;

    ShareWatchers(ServerState state, ServerDevice device, AgentSettings settings, Duration sendDelay,
                  PrintStream out, PrintStream err) {
        this.sendDelay = sendDelay;
        this.state = state;
        this.device = device;
        this.settings = settings;
        this.out = out;
        this.err = err;
        this.workers = new FolderSupervisor<>("share-watchers", settings.poll(), w -> reconcile());
    }

    void start() {
        workers.start();
    }

    /** Reads the share list and the paused shares again now instead of at the next poll. */
    void refresh() {
        workers.refresh();
    }

    /** What the server knows about each share's folder: a paused share shows as {@code paused}. */
    List<FolderStatus> status() {
        Map<String, FolderStatus> running = new HashMap<>();
        workers.running().forEach(w -> running.put(w.folderId(), w.status()));
        List<FolderStatus> all = new ArrayList<>();
        for (TServerFolder share : state.folders()) {
            FolderStatus s = running.get(share.getFolderId());
            all.add(s != null ? s : new FolderStatus(share.getName(), state.watchPaused(share.getFolderId())
                    ? "paused" : "starting", List.of(), List.of(), List.of(), List.of(), "", false, null));
        }
        all.sort(Comparator.comparing(FolderStatus::name, String.CASE_INSENSITIVE_ORDER));
        return all;
    }

    @Override
    public void close() {
        workers.close();
    }

    /** Starts workers for shares that became watched and stops those that are paused or ended. */
    private void reconcile() {
        Set<String> wanted = new HashSet<>();
        try {
            for (TServerFolder share : state.folders()) {
                if (state.watchPaused(share.getFolderId())) {
                    continue;
                }
                wanted.add(share.getFolderId());
                if (workers.get(share.getFolderId()) == null && workers.add(share.getFolderId(),
                        new ShareWorker(share, state, device, settings, sendDelay, out, err))) {
                    out.println(share.getName() + ": watching " + share.getPath());
                }
            }
        } catch (RuntimeException e) {
            err.println(ErrorCode.SHARE_LIST_UNREADABLE.in("could not read the share list: " + e.getMessage()));
            return;
        }
        workers.retainOnly(wanted);
    }
}
