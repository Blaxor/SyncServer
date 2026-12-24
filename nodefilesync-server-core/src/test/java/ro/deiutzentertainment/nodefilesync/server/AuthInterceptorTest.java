package ro.deiutzentertainment.nodefilesync.server;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersResponse;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkResponse;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthInterceptorTest {

    @TempDir
    Path state;

    private DeviceRegistry registry;
    private Server server;
    private ManagedChannel channel;
    private SyncServiceGrpc.SyncServiceBlockingStub blocking;
    private SyncServiceGrpc.SyncServiceStub async;
    private final AtomicInteger handled = new AtomicInteger();
    private final AtomicInteger chunkMessages = new AtomicInteger();
    private DeviceRegistry.Enrollment laptop;

    @BeforeEach
    void setUp() throws Exception {
        registry = new DeviceRegistry(state, new MutableClock(Instant.parse("2026-12-01T10:00:00Z")));
        laptop = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "laptop");
        String name = "auth-" + System.nanoTime();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(ServerInterceptors.intercept(new CountingService(), new AuthInterceptor(registry)))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        blocking = SyncServiceGrpc.newBlockingStub(channel);
        async = SyncServiceGrpc.newStub(channel);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    private static TRequestHeader header(String id, String secret) {
        return TRequestHeader.newBuilder().setDeviceId(id).setDeviceSecret(secret).setProtocolVersion(1).build();
    }

    private TListFoldersRequest list(TRequestHeader h) {
        return TListFoldersRequest.newBuilder().setHeader(h).build();
    }

    @Test
    void anEnrolledDeviceIsLetThrough() {
        blocking.listFolders(list(header(laptop.deviceId(), laptop.secret())));
        assertEquals(1, handled.get());
    }

    @Test
    void anUnknownDeviceIsRefusedWithAGenericError() {
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                () -> blocking.listFolders(list(header("no-such-id", "x"))));
        assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
        assertEquals(AuthInterceptor.GENERIC_REFUSAL, ex.getStatus().getDescription());
        assertEquals(0, handled.get());
    }

    @Test
    void aWrongSecretIsRefused() {
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                () -> blocking.listFolders(list(header(laptop.deviceId(), "guess"))));
        assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
        assertEquals(0, handled.get());
    }

    @Test
    void aCallWithoutCredentialsIsRefused() {
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                () -> blocking.listFolders(TListFoldersRequest.getDefaultInstance()));
        assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
        assertEquals(0, handled.get());
    }

    @Test
    void aRemovedDeviceIsRefusedAndToldWhy() {
        registry.remove(laptop.deviceId(), "laptop was sold");
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                () -> blocking.listFolders(list(header(laptop.deviceId(), laptop.secret()))));
        assertEquals(Status.Code.UNAUTHENTICATED, ex.getStatus().getCode());
        assertNotNull(ex.getStatus().getDescription());
        assertTrue(ex.getStatus().getDescription().contains("laptop was sold"), ex.getStatus().getDescription());
        assertEquals(0, handled.get());
    }

    @Test
    void enrollNeedsNoCredentials() {
        TEnrollResponse r = blocking.enroll(TEnrollRequest.newBuilder().setEnrollmentToken("t").build());
        assertEquals("enrolled", r.getDeviceId());
    }

    @Test
    void everyMessageOfAStreamIsChecked() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        StreamObserver<TUploadChunkRequest> upload = async.uploadChunk(new StreamObserver<>() {
            @Override
            public void onNext(TUploadChunkResponse value) {
            }

            @Override
            public void onError(Throwable t) {
                error.set(t);
                done.countDown();
            }

            @Override
            public void onCompleted() {
                done.countDown();
            }
        });
        upload.onNext(TUploadChunkRequest.newBuilder().setHeader(header(laptop.deviceId(), laptop.secret())).build());
        upload.onNext(TUploadChunkRequest.newBuilder().setHeader(header(laptop.deviceId(), "guess")).build());
        upload.onNext(TUploadChunkRequest.newBuilder().setHeader(header(laptop.deviceId(), laptop.secret())).build());
        upload.onCompleted();

        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertNotNull(error.get());
        assertEquals(Status.Code.UNAUTHENTICATED, Status.fromThrowable(error.get()).getCode());
        assertEquals(1, chunkMessages.get());
    }

    @Test
    void aValidStreamCompletes() throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        StreamObserver<TUploadChunkRequest> upload = async.uploadChunk(new StreamObserver<>() {
            @Override
            public void onNext(TUploadChunkResponse value) {
            }

            @Override
            public void onError(Throwable t) {
                error.set(t);
                done.countDown();
            }

            @Override
            public void onCompleted() {
                done.countDown();
            }
        });
        upload.onNext(TUploadChunkRequest.newBuilder().setHeader(header(laptop.deviceId(), laptop.secret())).build());
        upload.onNext(TUploadChunkRequest.newBuilder().setHeader(header(laptop.deviceId(), laptop.secret())).build());
        upload.onCompleted();

        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertEquals(null, error.get());
        assertEquals(2, chunkMessages.get());
        assertFalse(registry.devices().isEmpty());
    }

    private final class CountingService extends SyncServiceGrpc.SyncServiceImplBase {

        @Override
        public void enroll(TEnrollRequest request, StreamObserver<TEnrollResponse> out) {
            out.onNext(TEnrollResponse.newBuilder().setDeviceId("enrolled").build());
            out.onCompleted();
        }

        @Override
        public void listFolders(TListFoldersRequest request, StreamObserver<TListFoldersResponse> out) {
            handled.incrementAndGet();
            out.onNext(TListFoldersResponse.getDefaultInstance());
            out.onCompleted();
        }

        @Override
        public StreamObserver<TUploadChunkRequest> uploadChunk(StreamObserver<TUploadChunkResponse> out) {
            return new StreamObserver<>() {
                @Override
                public void onNext(TUploadChunkRequest value) {
                    chunkMessages.incrementAndGet();
                }

                @Override
                public void onError(Throwable t) {
                }

                @Override
                public void onCompleted() {
                    out.onNext(TUploadChunkResponse.newBuilder().setStored(true).build());
                    out.onCompleted();
                }
            };
        }
    }

    private ErrorCode refusal(String id, String secret) {
        StatusRuntimeException ex = assertThrows(StatusRuntimeException.class,
                () -> blocking.listFolders(list(header(id, secret))));
        return RemoteError.code(ex).orElseThrow();
    }

    @Test
    void aRemovedDeviceGetsAnotherCodeThanAnUnknownOne() {
        assertEquals(ErrorCode.DEVICE_REFUSED, refusal("no-such-id", "x"));
        assertEquals(ErrorCode.DEVICE_REFUSED, refusal(laptop.deviceId(), "guess"));

        registry.remove(laptop.deviceId(), "laptop was sold");

        assertEquals(ErrorCode.DEVICE_REMOVED, refusal(laptop.deviceId(), laptop.secret()));
        assertEquals(ErrorCode.DEVICE_REFUSED, refusal(laptop.deviceId(), "guess"));
    }
}
