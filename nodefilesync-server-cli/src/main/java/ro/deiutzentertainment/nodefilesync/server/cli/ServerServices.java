package ro.deiutzentertainment.nodefilesync.server.cli;

import ro.deiutzentertainment.nodefilesync.server.Coordinator;
import ro.deiutzentertainment.nodefilesync.server.DeviceRegistry;
import ro.deiutzentertainment.nodefilesync.server.FolderMover;
import ro.deiutzentertainment.nodefilesync.server.ServerFolderPathRules;
import ro.deiutzentertainment.nodefilesync.server.ServerState;

import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;

/** The server's state objects, opened on one state folder and files root. */
public final class ServerServices implements AutoCloseable {

    private final ServerState state;
    private final DeviceRegistry registry;
    private final Coordinator coordinator;
    private final FolderMover mover;
    private final Clock clock;

    private ServerServices(ServerState state, DeviceRegistry registry, Coordinator coordinator, FolderMover mover,
                           Clock clock) {
        this.state = state;
        this.registry = registry;
        this.coordinator = coordinator;
        this.mover = mover;
        this.clock = clock;
    }

    public static ServerServices open(Path stateDir, Path filesDir, Clock clock) {
        ServerState state = new ServerState(stateDir);
        Coordinator coordinator = new Coordinator(state);
        FolderMover mover = new FolderMover(state, coordinator, new ServerFolderPathRules(filesDir, stateDir, Set.of()));
        return new ServerServices(state, new DeviceRegistry(stateDir, clock), coordinator, mover, clock);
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

    public Clock clock() {
        return clock;
    }

    /** Writes the devices' exact last-seen times. */
    @Override
    public void close() {
        registry.flush();
    }
}
