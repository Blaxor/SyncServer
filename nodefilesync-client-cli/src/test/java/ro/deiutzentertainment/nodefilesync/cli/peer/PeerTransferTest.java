package ro.deiutzentertainment.nodefilesync.cli.peer;

import com.google.protobuf.ByteString;
import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.ManagedChannel;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.sync.TestSyncServer;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.chunk.Chunk;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.core.peer.ChunkSource;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;
import ro.deiutzentertainment.nodefilesync.proto.PeerServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TAnnouncePeerRequest;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TFetchChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetPeerTicketRequest;
import ro.deiutzentertainment.nodefilesync.proto.THoldsChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListPeersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One device serving chunks and another fetching them, over real connections, with a real server. */
class PeerTransferTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final byte[] CONTENT = "level 7, all coins".getBytes(UTF_8);
    private static final String CHUNK = Chunk.idOf(CONTENT);
    private static final String OTHER_CHUNK = Chunk.idOf(new byte[]{1});

    /** A clock that moves only when told to. */
    private static final class MovedClock extends Clock {
        private volatile Duration ahead = Duration.ZERO;

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.now().plus(ahead);
        }
    }

    @TempDir
    Path tmp;

    private final MovedClock pcClock = new MovedClock();
    private final MovedClock laptopClock = new MovedClock();
    private final AtomicInteger ticketsAsked = new AtomicInteger();
    private final ByteArrayOutputStream warnings = new ByteArrayOutputStream();
    private final HeldChunks held = new HeldChunks(() -> { });
    private TestSyncServer server;
    private ManagedChannel channel;
    private TDeviceCredentials laptop;
    private TDeviceCredentials pc;
    private PeerServer serving;

    @BeforeEach
    void setUp() throws Exception {
        server = new TestSyncServer(tmp.resolve("server"));
        channel = server.channel();
        laptop = server.enroll("laptop");
        pc = server.enroll("pc");
        sync().createFolder(TCreateFolderRequest.newBuilder().setHeader(header(laptop)).setFolderId(FOLDER_ID)
                .setName("Saves").build());
        join(laptop);
        join(pc);
        held.addStaged(CHUNK, Files.write(tmp.resolve("chunk"), CONTENT));
        serving = peerServer(0);
        serving.serve(FOLDER_ID, held);
    }

    @AfterEach
    void tearDown() {
        serving.close();
        channel.shutdownNow();
        server.close();
    }

    private PeerServer peerServer(int port) {
        return new PeerServer(port, channel, pc, pcClock, new PrintStream(warnings, true, UTF_8));
    }

    /** Starts the serving device and waits until the server lists it, which is when it can check tickets. */
    private void startServing() throws InterruptedException {
        serving.start();
        TListPeersRequest question = TListPeersRequest.newBuilder().setHeader(header(laptop))
                .setFolderId(FOLDER_ID).build();
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (sync().listPeers(question).getPeersCount() == 0) {
            assertTrue(System.nanoTime() < end, "the serving device was not listed");
            Thread.sleep(20);
        }
    }

    private SyncServiceGrpc.SyncServiceBlockingStub sync() {
        return SyncServiceGrpc.newBlockingStub(channel);
    }

    private static TRequestHeader header(TDeviceCredentials c) {
        return TRequestHeader.newBuilder().setDeviceId(c.getDeviceId()).setDeviceSecret(c.getDeviceSecret())
                .setDeviceTimeMillis(System.currentTimeMillis()).setProtocolVersion(ProtocolVersion.CURRENT).build();
    }

    private void join(TDeviceCredentials device) {
        sync().getManifest(TGetManifestRequest.newBuilder().setHeader(header(device)).setFolderId(FOLDER_ID)
                .setReportsState(true).build());
    }

    private PeerSources laptopSources() {
        Channel counted = ClientInterceptors.intercept(channel, new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                if (method.getBareMethodName().equals("GetPeerTicket")) {
                    ticketsAsked.incrementAndGet();
                }
                return next.newCall(method, options);
            }
        });
        return PeerSources.find(counted, laptop, laptopClock, FOLDER_ID);
    }

    private TSignedTicket ticket() {
        return sync().getPeerTicket(TGetPeerTicketRequest.newBuilder().setHeader(header(laptop))
                .setFolderId(FOLDER_ID).setServingDeviceId(pc.getDeviceId()).build()).getTicket();
    }

    /** Asks the serving device directly and returns the error it answers with. */
    private StatusRuntimeException refusal(TSignedTicket ticket, String folderId) {
        ManagedChannel direct = NettyChannelBuilder.forAddress("127.0.0.1", serving.port()).usePlaintext().build();
        try {
            PeerServiceGrpc.PeerServiceBlockingStub stub = PeerServiceGrpc.newBlockingStub(direct);
            StatusRuntimeException onHeld = assertThrows(StatusRuntimeException.class, () -> stub.holdsChunks(
                    THoldsChunksRequest.newBuilder().setTicket(ticket).setFolderId(folderId).build()));
            StatusRuntimeException onFetch = assertThrows(StatusRuntimeException.class, () -> stub.fetchChunk(
                    TFetchChunkRequest.newBuilder().setTicket(ticket).setFolderId(folderId).build()));
            assertEquals(RemoteError.code(onHeld), RemoteError.code(onFetch));
            return onFetch;
        } finally {
            direct.shutdownNow();
        }
    }

    @Test
    void aDeviceFetchesAChunkAnotherDeviceHolds() throws Exception {
        startServing();
        try (PeerSources peers = laptopSources()) {
            ChunkSource source = peers.sources().getFirst();

            assertEquals("pc", source.name());
            assertEquals(Set.of(CHUNK), source.held(List.of(OTHER_CHUNK, CHUNK)));
            assertArrayEquals(CONTENT, source.fetch(CHUNK).orElseThrow());
        }
    }

    @Test
    void aChunkTheDeviceDoesNotHoldIsNotAvailable() throws Exception {
        startServing();
        try (PeerSources peers = laptopSources()) {
            assertEquals(Optional.empty(), peers.sources().getFirst().fetch(OTHER_CHUNK));
        }
    }

    @Test
    void askingForVeryManyChunksWorks() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 50_000; i++) {
            ids.add("%064x".formatted(i));
        }
        ids.add(CHUNK);
        startServing();
        try (PeerSources peers = laptopSources()) {
            assertEquals(Set.of(CHUNK), peers.sources().getFirst().held(ids));
        }
    }

    @Test
    void stoppingWithOldChunksKeepsTheFolderThatIsServedAnew() throws Exception {
        startServing();
        serving.stopServing(FOLDER_ID, new HeldChunks(() -> { }));
        try (PeerSources peers = laptopSources()) {
            assertEquals(Set.of(CHUNK), peers.sources().getFirst().held(List.of(CHUNK)));
        }
    }

    @Test
    void aFolderThatIsNoLongerServedGivesNothing() throws Exception {
        startServing();
        serving.stopServing(FOLDER_ID, held);
        try (PeerSources peers = laptopSources()) {
            ChunkSource source = peers.sources().getFirst();

            assertEquals(Set.of(), source.held(List.of(CHUNK)));
            assertEquals(Optional.empty(), source.fetch(CHUNK));
        }
    }

    @Test
    void aCallWithoutATicketIsRefused() throws Exception {
        startServing();

        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                RemoteError.code(refusal(TSignedTicket.getDefaultInstance(), FOLDER_ID)));
    }

    @Test
    void aTicketForAnotherFolderIsRefused() throws Exception {
        startServing();

        assertEquals(Optional.of(ErrorCode.TICKET_REFUSED),
                RemoteError.code(refusal(ticket(), "7c9e6679-7425-40de-944b-e07fc1f90ae7")));
    }

    @Test
    void anOldTicketIsRefusedAsExpired() throws Exception {
        startServing();
        TSignedTicket ticket = ticket();
        pcClock.ahead = Duration.ofMinutes(16);

        assertEquals(Optional.of(ErrorCode.TICKET_EXPIRED), RemoteError.code(refusal(ticket, FOLDER_ID)));
    }

    @Test
    void aServingDeviceWithAWrongClockStillAcceptsFreshTickets() throws Exception {
        pcClock.ahead = Duration.ofHours(5);
        startServing();
        try (PeerSources peers = laptopSources()) {
            assertArrayEquals(CONTENT, peers.sources().getFirst().fetch(CHUNK).orElseThrow());
        }
    }

    @Test
    void aTicketIsReusedAndRenewedBeforeItExpires() throws Exception {
        startServing();
        try (PeerSources peers = laptopSources()) {
            ChunkSource source = peers.sources().getFirst();
            source.held(List.of(CHUNK));
            source.fetch(CHUNK);
            assertEquals(1, ticketsAsked.get());

            laptopClock.ahead = Duration.ofMinutes(14);
            source.fetch(CHUNK);
            assertEquals(2, ticketsAsked.get());
        }
    }

    @Test
    void anOversizedRequestIsRejected() throws Exception {
        startServing();
        ManagedChannel direct = NettyChannelBuilder.forAddress("127.0.0.1", serving.port()).usePlaintext().build();
        try {
            StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                    () -> PeerServiceGrpc.newBlockingStub(direct).holdsChunks(THoldsChunksRequest.newBuilder()
                            .addChunkIds(ByteString.copyFrom(new byte[2 * 1024 * 1024])).build()));
            assertTrue(Set.of(Status.Code.RESOURCE_EXHAUSTED, Status.Code.CANCELLED)
                    .contains(e.getStatus().getCode()), e.toString());
        } finally {
            direct.shutdownNow();
        }
    }

    @Test
    void aStoppedDeviceIsNoLongerFound() throws Exception {
        startServing();
        serving.close();
        try (PeerSources peers = laptopSources()) {
            assertEquals(List.of(), peers.sources());
        }
    }

    @Test
    void aDeviceStoppedWhileItAnnouncesItselfIsNotListedAfterwards() throws Exception {
        CountDownLatch announcing = new CountDownLatch(1);
        CountDownLatch arrived = new CountDownLatch(1);
        PeerServer stopped = new PeerServer(0, slowFirstAnnouncement(announcing, arrived), pc, pcClock,
                new PrintStream(warnings, true, UTF_8));
        stopped.start();
        assertTrue(announcing.await(20, TimeUnit.SECONDS));

        stopped.close();

        assertTrue(arrived.await(20, TimeUnit.SECONDS));
        try (PeerSources peers = laptopSources()) {
            assertEquals(List.of(), peers.sources());
        }
    }

    /** A connection to the server on which the first announcement needs half a second to arrive, even when interrupted. */
    private Channel slowFirstAnnouncement(CountDownLatch announcing, CountDownLatch arrived) {
        return ClientInterceptors.intercept(channel, new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                if (method.getBareMethodName().equals("AnnouncePeer") && announcing.getCount() > 0) {
                    announcing.countDown();
                    long end = System.nanoTime() + Duration.ofMillis(500).toNanos();
                    while (System.nanoTime() < end) {
                        LockSupport.parkNanos(end - System.nanoTime());
                        Thread.interrupted();
                    }
                    sync().announcePeer(TAnnouncePeerRequest.newBuilder().setHeader(header(pc)).setPort(1).build());
                    arrived.countDown();
                }
                return next.newCall(method, options);
            }
        });
    }

    @Test
    void aDeviceThatCannotBeReachedFailsTheCall() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        sync().announcePeer(TAnnouncePeerRequest.newBuilder().setHeader(header(pc)).setPort(closedPort).build());
        try (PeerSources peers = laptopSources()) {
            ChunkSource source = peers.sources().getFirst();

            assertThrows(StatusRuntimeException.class, () -> source.held(List.of(CHUNK)));
        }
    }

    @Test
    void withoutTheServerNoDevicesAreFound() {
        server.close();
        try (PeerSources peers = laptopSources()) {
            assertEquals(List.of(), peers.sources());
        }
    }

    @Test
    void aPortInUseIsReportedAndNothingIsAnnounced() throws IOException {
        try (ServerSocket taken = new ServerSocket(0); PeerServer second = peerServer(taken.getLocalPort())) {
            second.start();

            assertTrue(warnings.toString(UTF_8).contains(ErrorCode.PEER_PORT_UNAVAILABLE.id()), warnings.toString(UTF_8));
            assertTrue(warnings.toString(UTF_8).contains(String.valueOf(taken.getLocalPort())));
            try (PeerSources peers = laptopSources()) {
                assertEquals(List.of(), peers.sources());
            }
        }
    }
}
