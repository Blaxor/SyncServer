package ro.deiutzentertainment.nodefilesync.server;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.core.peer.TicketVerifier;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetPeerTicketRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetTicketKeyRequest;
import ro.deiutzentertainment.nodefilesync.proto.TLeaveFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPeerTicket;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PeerTicketCallsTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
    private DeviceRegistry registry;
    private Server server;
    private ManagedChannel channel;
    private SyncServiceGrpc.SyncServiceBlockingStub stub;
    private TRequestHeader laptop;
    private TRequestHeader pc;

    @BeforeEach
    void setUp() throws Exception {
        registry = new DeviceRegistry(tmp.resolve("registry"), clock);
        ServerState state = new ServerState(tmp.resolve("state"));
        ServerFolderPathRules rules = new ServerFolderPathRules(tmp.resolve("files"), tmp.resolve("state"), Set.of());
        AlertLog alerts = new AlertLog();
        ChunkStore store = new ChunkStore(rules, FreeSpace.DISK);
        Coordinator coordinator = new Coordinator(state, id -> registry.device(id).isPresent(), alerts);
        ShareWriter writer = new ShareWriter(state, new ServerIndex(state), store, coordinator, rules, alerts,
                FreeSpace.DISK);
        SyncServiceImpl service = new SyncServiceImpl(registry, state, coordinator,
                new ShareJoiner(state, rules, alerts), store, writer, new TicketSigner(tmp.resolve("state"), clock), new PeerDirectory(clock));
        String name = "tickets-" + System.nanoTime();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(SyncServiceImpl.withAuthentication(service, registry)).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        stub = SyncServiceGrpc.newBlockingStub(channel);

        laptop = enroll("laptop");
        pc = enroll("pc");
        stub.createFolder(TCreateFolderRequest.newBuilder().setHeader(laptop).setFolderId(FOLDER_ID)
                .setName("Saves").build());
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    private TRequestHeader enroll(String name) throws Exception {
        DeviceRegistry.Enrollment e = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), name);
        return TRequestHeader.newBuilder().setDeviceId(e.deviceId()).setDeviceSecret(e.secret())
                .setDeviceTimeMillis(clock.millis()).setProtocolVersion(ProtocolVersion.CURRENT).build();
    }

    /** The device reports the version it holds, as every sync does; that makes it a member of the share. */
    private void join(TRequestHeader device) {
        stub.getManifest(TGetManifestRequest.newBuilder().setHeader(device).setFolderId(FOLDER_ID)
                .setReportsState(true).build());
    }

    private TSignedTicket ticket(TRequestHeader requester, String folderId, String servingDeviceId) {
        return stub.getPeerTicket(TGetPeerTicketRequest.newBuilder().setHeader(requester).setFolderId(folderId)
                .setServingDeviceId(servingDeviceId).build()).getTicket();
    }

    private ErrorCode refusal(TRequestHeader requester, String folderId, String servingDeviceId) {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> ticket(requester, folderId, servingDeviceId));
        return RemoteError.code(e).orElseThrow();
    }

    @Test
    void aMemberGetsATicketThatTheServingDeviceAccepts() throws Exception {
        join(laptop);
        join(pc);

        TSignedTicket ticket = ticket(laptop, FOLDER_ID, pc.getDeviceId());

        byte[] key = stub.getTicketKey(TGetTicketKeyRequest.newBuilder().setHeader(pc).build()).getPublicKey()
                .toByteArray();
        assertEquals(Optional.empty(),
                new TicketVerifier(key, pc.getDeviceId()).refusal(ticket, FOLDER_ID, clock.millis()));
        assertEquals(laptop.getDeviceId(), TPeerTicket.parseFrom(ticket.getTicket()).getRequesterId());
    }

    @Test
    void aDeviceThatDidNotJoinTheShareGetsNoTicket() {
        join(pc);
        assertEquals(ErrorCode.TICKET_NOT_ISSUED, refusal(laptop, FOLDER_ID, pc.getDeviceId()));
    }

    @Test
    void noTicketIsIssuedForAServingDeviceOutsideTheShare() {
        join(laptop);
        assertEquals(ErrorCode.TICKET_NOT_ISSUED, refusal(laptop, FOLDER_ID, pc.getDeviceId()));
    }

    @Test
    void aDeviceThatLeftTheShareGetsNoTicket() {
        join(laptop);
        join(pc);
        stub.leaveFolder(TLeaveFolderRequest.newBuilder().setHeader(laptop).setFolderId(FOLDER_ID).build());
        assertEquals(ErrorCode.TICKET_NOT_ISSUED, refusal(laptop, FOLDER_ID, pc.getDeviceId()));
    }

    @Test
    void noTicketIsIssuedForARemovedServingDevice() {
        join(laptop);
        join(pc);
        registry.remove(pc.getDeviceId(), "sold");
        assertEquals(ErrorCode.TICKET_NOT_ISSUED, refusal(laptop, FOLDER_ID, pc.getDeviceId()));
    }

    @Test
    void anUnknownShareIsNamedAsTheReason() {
        assertEquals(ErrorCode.SHARE_NOT_FOUND,
                refusal(laptop, "7c9e6679-7425-40de-944b-e07fc1f90ae7", pc.getDeviceId()));
    }

    @Test
    void aDeviceWithoutValidCredentialsGetsNeitherTicketNorKey() {
        TRequestHeader stranger = laptop.toBuilder().setDeviceSecret("wrong").build();

        assertEquals(ErrorCode.DEVICE_REFUSED, refusal(stranger, FOLDER_ID, pc.getDeviceId()));
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> stub.getTicketKey(TGetTicketKeyRequest.newBuilder().setHeader(stranger).build()));
        assertEquals(Optional.of(ErrorCode.DEVICE_REFUSED), RemoteError.code(e));
    }

    @Test
    void anUnsupportedProtocolVersionIsRefused() {
        TRequestHeader old = laptop.toBuilder().setProtocolVersion(999).build();

        assertEquals(ErrorCode.PROTOCOL_VERSION, refusal(old, FOLDER_ID, pc.getDeviceId()));
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> stub.getTicketKey(TGetTicketKeyRequest.newBuilder().setHeader(old).build()));
        assertEquals(Optional.of(ErrorCode.PROTOCOL_VERSION), RemoteError.code(e));
    }
}
