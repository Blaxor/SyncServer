package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.ForwardingClientCall;
import io.grpc.ForwardingClientCallListener;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.AfterEach;
import ro.deiutzentertainment.nodefilesync.cli.RequestHeaders;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerServer;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;
import ro.deiutzentertainment.nodefilesync.proto.TDownloadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TListPeersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPeer;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;

import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Devices whose server can be made slow, refuse chunks or lose the connection, for the tests with chunks from devices. */
abstract class SwarmTestBase extends SyncDevicesTestBase {

    static final int BIG = 1024 * 1024;

    /** The devices that give away their chunks, stopped after each test. */
    final List<PeerServer> serving = new ArrayList<>();

    /** The chunks that devices with a watched server asked the server for, one entry per request. */
    final ConcurrentLinkedQueue<String> askedServer = new ConcurrentLinkedQueue<>();

    @AfterEach
    void stopServing() {
        serving.forEach(PeerServer::close);
    }

    /** Lets the device give away its chunks and waits until the server tells the others about it. */
    HeldChunks serve(Device device, Device asking) throws Exception {
        HeldChunks held = new HeldChunks(() -> { });
        PeerServer peer = new PeerServer(0, device.channel, device.credentials, Clock.systemUTC(), System.err);
        serving.add(peer);
        peer.serve(FOLDER_ID, held);
        peer.start();
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!peersOf(asking).contains(device.name)) {
            assertTrue(System.nanoTime() < end, device.name + " was not listed");
            Thread.sleep(20);
        }
        return held;
    }

    /** Bytes that no two chunks share. */
    static byte[] content(int seed, int size) {
        byte[] bytes = new byte[size];
        new Random(seed).nextBytes(bytes);
        return bytes;
    }

    /** The ids of the file's chunks on the server, in file order. */
    List<String> chunksOf(String path) throws Exception {
        for (TFileMetadata f : pc.sync.manifest(FOLDER_ID).getManifest().getFilesList()) {
            if (FolderSync.relativePath(f).equals(path)) {
                return f.getChunksList().stream().map(TFileChunkMetadata::getId).toList();
            }
        }
        throw new AssertionError(path + " is not on the server");
    }

    void sendFromPc(String path, byte[] bytes) throws Exception {
        Files.write(pc.file(path), bytes);
        pc.sync();
    }

    /** Lets the server deliver this many chunks and then lose the connection. */
    static Function<String, StatusRuntimeException> cutOffAfter(int chunks) {
        AtomicInteger answered = new AtomicInteger();
        return id -> answered.getAndIncrement() < chunks ? null : noConnection();
    }

    static StatusRuntimeException noConnection() {
        return Status.UNAVAILABLE.withDescription("connection lost").asRuntimeException();
    }

    static StatusRuntimeException notOnServer() {
        return RemoteError.of(Status.NOT_FOUND, ErrorCode.CHUNK_NOT_ON_SERVER, "the server has no such chunk");
    }

    /** Lets the server answer each chunk request of the device with the given error, or normally when it is null. */
    void serverAnswers(Device device, Function<String, StatusRuntimeException> error) {
        device.sync = new FolderSync(answering(device, error), device.credentials, device.state, Clock.systemUTC(),
                p -> device.freeBytes.get());
    }

    /** The device's channel to a server that answers each chunk request as {@code serverAnswers} says. */
    Channel answering(Device device, Function<String, StatusRuntimeException> error) {
        return ClientInterceptors.intercept(device.channel, new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                ClientCall<Q, R> call = next.newCall(method, options);
                return method.getBareMethodName().equals("DownloadChunk") ? new RefusableCall<>(call, error) : call;
            }
        });
    }

    /** A chunk download that ends with an error chosen by the chunk's id. */
    private final class RefusableCall<Q, R> extends ForwardingClientCall.SimpleForwardingClientCall<Q, R> {
        private final Function<String, StatusRuntimeException> error;
        private volatile StatusRuntimeException refusal;

        RefusableCall(ClientCall<Q, R> call, Function<String, StatusRuntimeException> error) {
            super(call);
            this.error = error;
        }

        @Override
        public void start(Listener<R> listener, Metadata headers) {
            super.start(new ForwardingClientCallListener.SimpleForwardingClientCallListener<>(listener) {
                @Override
                public void onClose(Status status, Metadata trailers) {
                    StatusRuntimeException refused = refusal;
                    if (refused == null) {
                        super.onClose(status, trailers);
                    } else {
                        super.onClose(refused.getStatus(),
                                refused.getTrailers() == null ? new Metadata() : refused.getTrailers());
                    }
                }
            }, headers);
        }

        @Override
        public void sendMessage(Q message) {
            String id = ((TDownloadChunkRequest) message).getChunkId();
            askedServer.add(id);
            refusal = error.apply(id);
            if (refusal == null) {
                super.sendMessage(message);
            } else {
                super.cancel("refused by the test", null);
            }
        }

        @Override
        public void halfClose() {
            if (refusal == null) {
                super.halfClose();
            }
        }
    }

    List<String> peersOf(Device device) {
        return SyncServiceGrpc.newBlockingStub(device.channel).listPeers(TListPeersRequest.newBuilder()
                .setHeader(RequestHeaders.of(device.credentials, Clock.systemUTC())).setFolderId(FOLDER_ID).build())
                .getPeersList().stream().map(TPeer::getName).toList();
    }
}
