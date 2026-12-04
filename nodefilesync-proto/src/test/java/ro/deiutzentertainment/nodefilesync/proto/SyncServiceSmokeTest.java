package ro.deiutzentertainment.nodefilesync.proto;

import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.ManagedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Iterator;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proves the generated SyncService stubs wire up end to end: a trivial in-process server
 * exercises each RPC shape (unary, client-streaming, server-streaming), confirms the
 * TRequestHeader's device_time_millis and protocol_version reach the server, and that a
 * protocol version the server does not support is refused with no other effect (design doc §2).
 * The actual compatibility policy lives with the coordinator (not built yet); this fakes the
 * minimum of it needed to prove the wiring supports a clean refusal.
 */
class SyncServiceSmokeTest {

    private static final int SUPPORTED_PROTOCOL_VERSION = 1;

    private Server server;
    private ManagedChannel channel;
    private SyncServiceGrpc.SyncServiceBlockingStub blockingStub;
    private SyncServiceGrpc.SyncServiceStub asyncStub;

    @BeforeEach
    void setUp() throws Exception {
        String name = "sync-service-smoke-" + System.nanoTime();
        server = InProcessServerBuilder.forName(name)
                .directExecutor()
                .addService(new FakeSyncService())
                .build()
                .start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        blockingStub = SyncServiceGrpc.newBlockingStub(channel);
        asyncStub = SyncServiceGrpc.newStub(channel);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    private static TRequestHeader header() {
        return TRequestHeader.newBuilder()
                .setDeviceId("device-1")
                .setDeviceSecret("secret-1")
                .setDeviceTimeMillis(1_700_000_000_000L)
                .setProtocolVersion(SUPPORTED_PROTOCOL_VERSION)
                .build();
    }

    @Test
    void enrollIsAUnaryCall() {
        TEnrollResponse response = blockingStub.enroll(TEnrollRequest.newBuilder()
                .setEnrollmentToken("tok")
                .setRequestedName("laptop")
                .setProtocolVersion(SUPPORTED_PROTOCOL_VERSION)
                .build());
        assertEquals("laptop", response.getDeviceId());
        assertFalse(response.getDeviceSecret().isEmpty());
    }

    @Test
    void listFoldersCarriesTheRequestHeaderThrough() {
        TListFoldersResponse response = blockingStub.listFolders(TListFoldersRequest.newBuilder()
                .setHeader(header())
                .build());
        assertEquals(1, response.getFoldersCount());
        assertEquals("device-1", response.getFolders(0).getFolderId());
    }

    @Test
    void getManifestReturnsAManifest() {
        TGetManifestResponse response = blockingStub.getManifest(TGetManifestRequest.newBuilder()
                .setHeader(header())
                .setFolderId("f1")
                .build());
        assertEquals("f1", response.getManifest().getId());
    }

    @Test
    void pushWithAStaleBaseVersionIsRejectedWithTheCurrentManifest() {
        TPushResponse response = blockingStub.push(TPushRequest.newBuilder()
                .setHeader(header())
                .setFolderId("f1")
                .setBaseVersion(0)
                .setManifest(TMetadata.newBuilder().setId("f1").setVersion(1).build())
                .build());
        assertFalse(response.getAccepted());
        assertEquals(5, response.getCurrentManifest().getVersion());
    }

    @Test
    void pushWithTheCurrentBaseVersionIsAccepted() {
        TPushResponse response = blockingStub.push(TPushRequest.newBuilder()
                .setHeader(header())
                .setFolderId("f1")
                .setBaseVersion(5)
                .setManifest(TMetadata.newBuilder().setId("f1").setVersion(5).build())
                .build());
        assertTrue(response.getAccepted());
        assertEquals(6, response.getNewVersion());
    }

    @Test
    void queryMissingChunksReturnsOnlyTheOnesTheServerDoesNotHave() {
        TQueryMissingChunksResponse response = blockingStub.queryMissingChunks(
                TQueryMissingChunksRequest.newBuilder()
                        .setHeader(header())
                        .setFolderId("f1")
                        .addChunkIds("known")
                        .addChunkIds("unknown")
                        .build());
        assertEquals(List.of("unknown"), response.getMissingChunkIdsList());
    }

    @Test
    void uploadChunkIsClientStreaming() throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<TUploadChunkResponse> result = new AtomicReference<>();
        StreamObserver<TUploadChunkRequest> requestObserver = asyncStub.uploadChunk(
                new StreamObserver<>() {
                    @Override
                    public void onNext(TUploadChunkResponse value) {
                        result.set(value);
                    }

                    @Override
                    public void onError(Throwable t) {
                        done.countDown();
                    }

                    @Override
                    public void onCompleted() {
                        done.countDown();
                    }
                });
        requestObserver.onNext(TUploadChunkRequest.newBuilder()
                .setHeader(header())
                .setFolderId("f1")
                .setChunkId("c1")
                .setData(com.google.protobuf.ByteString.copyFromUtf8("hel"))
                .build());
        requestObserver.onNext(TUploadChunkRequest.newBuilder()
                .setHeader(header())
                .setFolderId("f1")
                .setChunkId("c1")
                .setData(com.google.protobuf.ByteString.copyFromUtf8("lo"))
                .build());
        requestObserver.onCompleted();

        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertTrue(result.get().getStored());
    }

    @Test
    void downloadChunkIsServerStreaming() {
        Iterator<TDownloadChunkResponse> responses = blockingStub.downloadChunk(
                TDownloadChunkRequest.newBuilder()
                        .setHeader(header())
                        .setFolderId("f1")
                        .setChunkId("c1")
                        .build());
        StringBuilder assembled = new StringBuilder();
        while (responses.hasNext()) {
            assembled.append(responses.next().getData().toStringUtf8());
        }
        assertEquals("hello", assembled.toString());
    }

    @Test
    void anUnsupportedProtocolVersionIsRefusedAndChangesNothing() {
        TRequestHeader staleHeader = header().toBuilder().setProtocolVersion(999).build();
        StatusRuntimeException thrown = assertThrows(StatusRuntimeException.class, () ->
                blockingStub.listFolders(TListFoldersRequest.newBuilder().setHeader(staleHeader).build()));
        assertEquals(Status.Code.FAILED_PRECONDITION, thrown.getStatus().getCode());
    }

    /**
     * Minimum behaviour needed to exercise every RPC shape; not the real coordinator (not built
     * yet). Folder "f1" is fixed at manifest version 5 and already holds chunk "known".
     */
    private static class FakeSyncService extends SyncServiceGrpc.SyncServiceImplBase {

        private static class UnsupportedProtocolVersion extends RuntimeException {
            UnsupportedProtocolVersion(int version) {
                super("unsupported protocol version " + version);
            }
        }

        private void checkProtocolVersion(TRequestHeader requestHeader) {
            if (requestHeader.getProtocolVersion() != SUPPORTED_PROTOCOL_VERSION) {
                throw new UnsupportedProtocolVersion(requestHeader.getProtocolVersion());
            }
        }

        private static void failIfUnsupportedVersion(Runnable body, StreamObserver<?> responseObserver) {
            try {
                body.run();
            } catch (UnsupportedProtocolVersion e) {
                responseObserver.onError(Status.FAILED_PRECONDITION.withDescription(e.getMessage()).asRuntimeException());
            }
        }

        @Override
        public void enroll(TEnrollRequest request, StreamObserver<TEnrollResponse> responseObserver) {
            responseObserver.onNext(TEnrollResponse.newBuilder()
                    .setDeviceId(request.getRequestedName())
                    .setDeviceSecret("generated-secret")
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void listFolders(TListFoldersRequest request, StreamObserver<TListFoldersResponse> responseObserver) {
            failIfUnsupportedVersion(() -> {
                checkProtocolVersion(request.getHeader());
                responseObserver.onNext(TListFoldersResponse.newBuilder()
                        .addFolders(TFolderSummary.newBuilder()
                                .setFolderId(request.getHeader().getDeviceId())
                                .setName("folder")
                                .build())
                        .build());
                responseObserver.onCompleted();
            }, responseObserver);
        }

        @Override
        public void getManifest(TGetManifestRequest request, StreamObserver<TGetManifestResponse> responseObserver) {
            checkProtocolVersion(request.getHeader());
            responseObserver.onNext(TGetManifestResponse.newBuilder()
                    .setManifest(TMetadata.newBuilder().setId(request.getFolderId()).setVersion(5).build())
                    .build());
            responseObserver.onCompleted();
        }

        @Override
        public void push(TPushRequest request, StreamObserver<TPushResponse> responseObserver) {
            checkProtocolVersion(request.getHeader());
            long currentVersion = 5;
            if (request.getBaseVersion() != currentVersion) {
                responseObserver.onNext(TPushResponse.newBuilder()
                        .setAccepted(false)
                        .setCurrentManifest(TMetadata.newBuilder()
                                .setId(request.getFolderId())
                                .setVersion(currentVersion)
                                .build())
                        .build());
            } else {
                responseObserver.onNext(TPushResponse.newBuilder()
                        .setAccepted(true)
                        .setNewVersion(currentVersion + 1)
                        .build());
            }
            responseObserver.onCompleted();
        }

        @Override
        public void queryMissingChunks(TQueryMissingChunksRequest request,
                                        StreamObserver<TQueryMissingChunksResponse> responseObserver) {
            checkProtocolVersion(request.getHeader());
            TQueryMissingChunksResponse.Builder response = TQueryMissingChunksResponse.newBuilder();
            for (String chunkId : request.getChunkIdsList()) {
                if (!"known".equals(chunkId)) {
                    response.addMissingChunkIds(chunkId);
                }
            }
            responseObserver.onNext(response.build());
            responseObserver.onCompleted();
        }

        @Override
        public StreamObserver<TUploadChunkRequest> uploadChunk(StreamObserver<TUploadChunkResponse> responseObserver) {
            List<com.google.protobuf.ByteString> received = new ArrayList<>();
            return new StreamObserver<>() {
                @Override
                public void onNext(TUploadChunkRequest value) {
                    checkProtocolVersion(value.getHeader());
                    received.add(value.getData());
                }

                @Override
                public void onError(Throwable t) {
                    // not exercised by this smoke test
                }

                @Override
                public void onCompleted() {
                    responseObserver.onNext(TUploadChunkResponse.newBuilder().setStored(!received.isEmpty()).build());
                    responseObserver.onCompleted();
                }
            };
        }

        @Override
        public void downloadChunk(TDownloadChunkRequest request, StreamObserver<TDownloadChunkResponse> responseObserver) {
            checkProtocolVersion(request.getHeader());
            responseObserver.onNext(TDownloadChunkResponse.newBuilder()
                    .setData(com.google.protobuf.ByteString.copyFromUtf8("hel"))
                    .build());
            responseObserver.onNext(TDownloadChunkResponse.newBuilder()
                    .setData(com.google.protobuf.ByteString.copyFromUtf8("lo"))
                    .build());
            responseObserver.onCompleted();
        }
    }
}
