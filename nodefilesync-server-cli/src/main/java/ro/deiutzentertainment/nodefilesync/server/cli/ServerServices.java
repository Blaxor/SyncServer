package ro.deiutzentertainment.nodefilesync.server.cli;

import ro.deiutzentertainment.nodefilesync.core.error.SettingException;
import ro.deiutzentertainment.nodefilesync.server.AlertLog;
import ro.deiutzentertainment.nodefilesync.server.ChunkStore;
import ro.deiutzentertainment.nodefilesync.server.Coordinator;
import ro.deiutzentertainment.nodefilesync.server.DeviceRegistry;
import ro.deiutzentertainment.nodefilesync.server.FolderMover;
import ro.deiutzentertainment.nodefilesync.server.FreeSpace;
import ro.deiutzentertainment.nodefilesync.server.ServerDevice;
import ro.deiutzentertainment.nodefilesync.server.PeerDirectory;
import ro.deiutzentertainment.nodefilesync.server.ServerFolderPathRules;
import ro.deiutzentertainment.nodefilesync.server.ServerIndex;
import ro.deiutzentertainment.nodefilesync.server.ServerState;
import ro.deiutzentertainment.nodefilesync.server.ShareJoiner;
import ro.deiutzentertainment.nodefilesync.server.ShareRetirer;
import ro.deiutzentertainment.nodefilesync.server.ShareWriter;
import ro.deiutzentertainment.nodefilesync.server.SyncServiceImpl;
import ro.deiutzentertainment.nodefilesync.server.TicketSigner;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.Set;

/** The server's state objects, opened on one state folder and files root. */
public final class ServerServices implements AutoCloseable {

    private final ServerState state;
    private final DeviceRegistry registry;
    private final Coordinator coordinator;
    private final FolderMover mover;
    private final ShareRetirer retirer;
    private final Clock clock;
    private final SyncServiceImpl syncService;
    private final Duration clockWarning;
    private final ServerDevice device;
    private volatile ShareWatchers watchers;

    /** The environment setting holding the device clock offset, in whole minutes, that raises a warning. */
    static final String CLOCK_WARNING_VARIABLE = "NODEFILESYNC_CLOCK_WARNING_MINUTES";

    private ServerServices(ServerState state, DeviceRegistry registry, Coordinator coordinator, FolderMover mover,
                           ShareRetirer retirer, Clock clock, SyncServiceImpl syncService, Duration clockWarning,
                           ServerDevice device) {
        this.device = device;
        this.clockWarning = clockWarning;
        this.state = state;
        this.registry = registry;
        this.coordinator = coordinator;
        this.mover = mover;
        this.retirer = retirer;
        this.clock = clock;
        this.syncService = syncService;
    }

    /** The clock warning limit set in the environment, 5 minutes when unset. */
    static Duration clockWarning(Map<String, String> environment) {
        String value = environment.get(CLOCK_WARNING_VARIABLE);
        if (value == null || value.isBlank()) {
            return SyncServiceImpl.DEFAULT_CLOCK_WARNING;
        }
        try {
            long minutes = Long.parseLong(value.trim());
            if (minutes >= 0) {
                return Duration.ofMinutes(minutes);
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new SettingException(CLOCK_WARNING_VARIABLE + " must be a whole number of minutes, not " + value);
    }

    public static ServerServices open(Path stateDir, Path filesDir, Clock clock) {
        Duration clockWarning = clockWarning(System.getenv());
        ServerState state = new ServerState(stateDir);
        DeviceRegistry registry = new DeviceRegistry(stateDir, clock);
        AlertLog alerts = new AlertLog();
        Coordinator coordinator = new Coordinator(state, id -> registry.device(id).isPresent(), alerts);
        ServerFolderPathRules rules = new ServerFolderPathRules(filesDir, stateDir, Set.of());
        FolderMover mover = new FolderMover(state, coordinator, rules);
        ChunkStore store = new ChunkStore(rules, FreeSpace.DISK);
        ServerIndex index = new ServerIndex(state);
        ShareWriter writer = new ShareWriter(state, index, store, coordinator, rules, alerts, FreeSpace.DISK);
        SyncServiceImpl sync = new SyncServiceImpl(registry, state, coordinator, new ShareJoiner(state, rules, alerts),
                store, writer, new TicketSigner(stateDir, clock), new PeerDirectory(clock), clockWarning);
        return new ServerServices(state, registry, coordinator, mover, new ShareRetirer(state, coordinator, store, clock),
                clock, sync, clockWarning, new ServerDevice(state, index, writer, coordinator));
    }

    /** The sync protocol service devices talk to. */
    public SyncServiceImpl syncService() {
        return syncService;
    }

    /** The server as a device of its own shares: it finds edits made directly in the shares' folders. */
    public ServerDevice device() {
        return device;
    }

    /** The running server's share watchers, or null when this is not the running server. */
    ShareWatchers watchers() {
        return watchers;
    }

    void watchers(ShareWatchers running) {
        this.watchers = running;
    }

    public ServerState state() {
        return state;
    }

    public DeviceRegistry registry() {
        return registry;
    }

    public Coordinator coordinator() {
        return coordinator;
    }

    public FolderMover mover() {
        return mover;
    }

    public ShareRetirer retirer() {
        return retirer;
    }

    /** A device clock offset larger than this, either way, is shown as a warning. */
    public Duration clockWarning() {
        return clockWarning;
    }

    public Clock clock() {
        return clock;
    }

    /** Writes the devices' exact last-seen times. */
    @Override
    public void close() {
        registry.flush();
    }
}
