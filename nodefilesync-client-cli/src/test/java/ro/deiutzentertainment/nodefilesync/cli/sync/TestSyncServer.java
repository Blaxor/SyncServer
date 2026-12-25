package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;
import ro.deiutzentertainment.nodefilesync.server.AlertLog;
import ro.deiutzentertainment.nodefilesync.server.ChunkStore;
import ro.deiutzentertainment.nodefilesync.server.Coordinator;
import ro.deiutzentertainment.nodefilesync.server.DeviceRegistry;
import ro.deiutzentertainment.nodefilesync.server.FreeSpace;
import ro.deiutzentertainment.nodefilesync.server.PeerDirectory;
import ro.deiutzentertainment.nodefilesync.server.ServerFolderPathRules;
import ro.deiutzentertainment.nodefilesync.server.ServerIndex;
import ro.deiutzentertainment.nodefilesync.server.ServerState;
import ro.deiutzentertainment.nodefilesync.server.ShareJoiner;
import ro.deiutzentertainment.nodefilesync.server.ShareRetirer;
import ro.deiutzentertainment.nodefilesync.server.ShareWriter;
import ro.deiutzentertainment.nodefilesync.server.SyncServiceImpl;
import ro.deiutzentertainment.nodefilesync.server.TicketSigner;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/** A real server on a free local port, with its shares under {@code <dir>/files}. */
public final class TestSyncServer implements AutoCloseable {

    public final Path files;
    public final ChunkStore store;
    public final AtomicLong freeBytes = new AtomicLong(Long.MAX_VALUE);
    private final DeviceRegistry registry;
    private final ServerState state;
    private final Coordinator coordinator;
    private final Server server;

    public TestSyncServer(Path dir) throws IOException {
        this(dir, Clock.systemUTC());
    }

    /** A server whose own clock is the given one, so a device can be made to look off. */
    public TestSyncServer(Path dir, Clock serverClock) throws IOException {
        files = Files.createDirectories(dir.resolve("files"));
        Path stateDir = dir.resolve("state");
        registry = new DeviceRegistry(dir.resolve("registry"), serverClock);
        state = new ServerState(stateDir);
        ServerFolderPathRules rules = new ServerFolderPathRules(files, stateDir, Set.of());
        AlertLog alerts = new AlertLog();
        FreeSpace space = path -> freeBytes.get();
        store = new ChunkStore(rules, space);
        coordinator = new Coordinator(state);
        ShareWriter writer = new ShareWriter(state, new ServerIndex(state), store, coordinator, rules, alerts, space);
        SyncServiceImpl service = new SyncServiceImpl(registry, state, coordinator,
                new ShareJoiner(state, rules, alerts), store, writer, new TicketSigner(stateDir, serverClock), new PeerDirectory(serverClock));
        server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .addService(SyncServiceImpl.withAuthentication(service, registry)).build().start();
    }

    /** Ends the share for every device, as the administrator does; false if there is no such share. */
    public boolean unshare(String folderId) {
        return new ShareRetirer(state, coordinator, store, Clock.systemUTC()).retire(folderId);
    }

    /** What the server holds of a share's manifest. */
    public ServerState state() {
        return state;
    }

    public Coordinator coordinator() {
        return coordinator;
    }

    public String address() {
        return "127.0.0.1:" + server.getPort();
    }

    public ManagedChannel channel() {
        return NettyChannelBuilder.forTarget(address()).usePlaintext().build();
    }

    /** Enrolls a device the way {@code enroll} does and returns what it would save. */
    public TDeviceCredentials enroll(String name) {
        ManagedChannel channel = channel();
        try {
            TEnrollResponse r = SyncServiceGrpc.newBlockingStub(channel).enroll(TEnrollRequest.newBuilder()
                    .setEnrollmentToken(registry.createToken(Duration.ofHours(1)).token()).setRequestedName(name)
                    .setProtocolVersion(ProtocolVersion.CURRENT).build());
            return TDeviceCredentials.newBuilder().setServerAddress(address()).setDeviceId(r.getDeviceId())
                    .setDeviceSecret(r.getDeviceSecret()).build();
        } finally {
            channel.shutdownNow();
        }
    }

    @Override
    public void close() {
        server.shutdownNow();
    }
}
