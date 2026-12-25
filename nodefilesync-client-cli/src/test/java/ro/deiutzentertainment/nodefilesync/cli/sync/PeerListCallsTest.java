package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TAnnouncePeerRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetTicketKeyRequest;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListPeersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPeer;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PeerListCallsTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private TestSyncServer server;
    private ManagedChannel channel;
    private SyncServiceGrpc.SyncServiceBlockingStub stub;
    private TRequestHeader laptop;
    private TRequestHeader pc;

    @BeforeEach
    void setUp() throws Exception {
        server = new TestSyncServer(tmp);
        channel = server.channel();
        stub = SyncServiceGrpc.newBlockingStub(channel);
        laptop = header(server.enroll("laptop"), Duration.ZERO);
        pc = header(server.enroll("pc"), Duration.ZERO);
        stub.createFolder(TCreateFolderRequest.newBuilder().setHeader(laptop).setFolderId(FOLDER_ID)
                .setName("Saves").build());
        join(laptop);
        join(pc);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.close();
    }

    private static TRequestHeader header(TDeviceCredentials c, Duration clockOffset) {
        return TRequestHeader.newBuilder().setDeviceId(c.getDeviceId()).setDeviceSecret(c.getDeviceSecret())
                .setDeviceTimeMillis(System.currentTimeMillis() + clockOffset.toMillis())
                .setProtocolVersion(ProtocolVersion.CURRENT).build();
    }

    private void join(TRequestHeader device) {
        stub.getManifest(TGetManifestRequest.newBuilder().setHeader(device).setFolderId(FOLDER_ID)
                .setReportsState(true).build());
    }

    private void announce(TRequestHeader device, int port) {
        stub.announcePeer(TAnnouncePeerRequest.newBuilder().setHeader(device).setPort(port).build());
    }

    private List<TPeer> peers(TRequestHeader device, String folderId) {
        return stub.listPeers(TListPeersRequest.newBuilder().setHeader(device).setFolderId(folderId).build())
                .getPeersList();
    }

    @Test
    void aMemberSeesTheOtherServingMemberAtItsConnectionAddress() {
        announce(laptop, 7444);
        announce(pc, 7555);

        assertEquals(List.of(TPeer.newBuilder().setDeviceId(pc.getDeviceId()).setName("pc")
                .setAddress("127.0.0.1").setPort(7555).build()), peers(laptop, FOLDER_ID));
    }

    @Test
    void aDeviceThatStoppedServingIsNotListed() {
        announce(pc, 7555);
        announce(pc, 0);

        assertEquals(List.of(), peers(laptop, FOLDER_ID));
    }

    @Test
    void aServingDeviceOutsideTheShareIsNotListed() {
        announce(header(server.enroll("tablet"), Duration.ZERO), 7555);

        assertEquals(List.of(), peers(laptop, FOLDER_ID));
    }

    @Test
    void aDeviceOutsideTheShareSeesNoDevices() {
        announce(pc, 7555);
        TRequestHeader tablet = header(server.enroll("tablet"), Duration.ZERO);

        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> peers(tablet, FOLDER_ID));
        assertEquals(Optional.of(ErrorCode.TICKET_NOT_ISSUED), RemoteError.code(e));
    }

    @Test
    void anUnknownShareIsNamedAsTheReason() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> peers(laptop, "7c9e6679-7425-40de-944b-e07fc1f90ae7"));
        assertEquals(Optional.of(ErrorCode.SHARE_NOT_FOUND), RemoteError.code(e));
    }

    @Test
    void theTicketKeyComesWithHowFarTheDevicesClockIsOff() {
        TRequestHeader fast = pc.toBuilder()
                .setDeviceTimeMillis(System.currentTimeMillis() + Duration.ofMinutes(10).toMillis()).build();

        long offset = stub.getTicketKey(TGetTicketKeyRequest.newBuilder().setHeader(fast).build())
                .getClockOffsetMillis();

        assertTrue(Math.abs(offset - Duration.ofMinutes(10).toMillis()) < 30_000, "offset " + offset);
    }
}
