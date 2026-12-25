package ro.deiutzentertainment.nodefilesync.server;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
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
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncServiceImplTest {

    @TempDir
    Path state;

    private DeviceRegistry registry;
    private Server server;
    private ManagedChannel channel;
    private SyncServiceGrpc.SyncServiceBlockingStub stub;

    @BeforeEach
    void setUp() throws Exception {
        registry = new DeviceRegistry(state, new MutableClock(Instant.parse("2026-12-01T10:00:00Z")));
        String name = "sync-" + System.nanoTime();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(SyncServiceImpl.withAuthentication(service(), registry))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        stub = SyncServiceGrpc.newBlockingStub(channel);
    }

    private SyncServiceImpl service() {
        ServerState serverState = new ServerState(state.resolve("server"));
        ServerFolderPathRules rules = new ServerFolderPathRules(state.resolve("files"), state.resolve("server"), Set.of());
        AlertLog alerts = new AlertLog();
        ChunkStore store = new ChunkStore(rules, FreeSpace.DISK);
        Coordinator coordinator = new Coordinator(serverState);
        return new SyncServiceImpl(registry, serverState, coordinator, new ShareJoiner(serverState, rules, alerts), store,
                new ShareWriter(serverState, new ServerIndex(serverState), store, coordinator, rules, alerts, FreeSpace.DISK),
                new TicketSigner(state.resolve("server"), Clock.systemUTC()), new PeerDirectory(Clock.systemUTC()));
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    private static TEnrollRequest request(String token, String name) {
        return TEnrollRequest.newBuilder().setEnrollmentToken(token).setRequestedName(name)
                .setProtocolVersion(ProtocolVersion.CURRENT).build();
    }

    @Test
    void enrollingReturnsCredentialsThatAuthenticate() {
        String token = registry.createToken(Duration.ofHours(1)).token();
        TEnrollResponse r = stub.enroll(request(token, "pc"));

        assertEquals(DeviceRegistry.AuthOutcome.OK, registry.authenticate(r.getDeviceId(), r.getDeviceSecret()).outcome());
        assertEquals("pc", registry.device(r.getDeviceId()).orElseThrow().getName());
    }

    @Test
    void anUnknownTokenIsRefused() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.enroll(request("nope", "pc")));
        assertEquals(Status.Code.PERMISSION_DENIED, e.getStatus().getCode());
        assertTrue(registry.devices().isEmpty());
    }

    @Test
    void aTakenNameIsRefusedAndTheTokenStaysUnspent() {
        stub.enroll(request(registry.createToken(Duration.ofHours(1)).token(), "pc"));
        String token = registry.createToken(Duration.ofHours(1)).token();

        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.enroll(request(token, "PC")));
        assertEquals(Status.Code.INVALID_ARGUMENT, e.getStatus().getCode());
        assertTrue(e.getStatus().getDescription().contains("already used"), e.getStatus().getDescription());
        assertEquals(1, registry.tokens().size());
    }

    @Test
    void anUnsupportedProtocolVersionIsRefusedAndTheTokenStaysUnspent() {
        String token = registry.createToken(Duration.ofHours(1)).token();
        TEnrollRequest old = request(token, "pc").toBuilder().setProtocolVersion(999).build();

        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.enroll(old));
        assertEquals(Status.Code.FAILED_PRECONDITION, e.getStatus().getCode());
        assertTrue(e.getStatus().getDescription().contains("999"), e.getStatus().getDescription());
        assertEquals(1, registry.tokens().size());
        assertTrue(registry.devices().isEmpty());
    }

    private ErrorCode refusal(TEnrollRequest request) {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> stub.enroll(request));
        return RemoteError.code(e).orElseThrow();
    }

    @Test
    void everyReasonToRefuseAnEnrollmentHasItsOwnCode() {
        stub.enroll(request(registry.createToken(Duration.ofHours(1)).token(), "pc"));
        String token = registry.createToken(Duration.ofHours(1)).token();

        assertEquals(ErrorCode.TOKEN_REFUSED, refusal(request("nope", "laptop")));
        assertEquals(ErrorCode.DEVICE_NAME_TAKEN, refusal(request(token, "PC")));
        assertEquals(ErrorCode.DEVICE_NAME_INVALID, refusal(request(token, "")));
        assertEquals(ErrorCode.PROTOCOL_VERSION,
                refusal(request(token, "laptop").toBuilder().setProtocolVersion(999).build()));
    }
}
