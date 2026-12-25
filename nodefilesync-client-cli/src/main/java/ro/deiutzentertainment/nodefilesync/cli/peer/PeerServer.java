package ro.deiutzentertainment.nodefilesync.cli.peer;

import com.google.protobuf.ByteString;
import io.grpc.Channel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import ro.deiutzentertainment.nodefilesync.cli.RequestHeaders;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.core.error.SettingException;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;
import ro.deiutzentertainment.nodefilesync.core.peer.TicketVerifier;
import ro.deiutzentertainment.nodefilesync.core.transfer.TransitCodec;
import ro.deiutzentertainment.nodefilesync.proto.PeerServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TAnnouncePeerRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TFetchChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TFetchChunkResponse;
import ro.deiutzentertainment.nodefilesync.proto.TGetTicketKeyRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetTicketKeyResponse;
import ro.deiutzentertainment.nodefilesync.proto.THoldsChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.THoldsChunksResponse;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;

import java.io.IOException;
import java.io.PrintStream;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Gives chunks of this device's folders to other devices. While it runs it tells the server every minute
 * that this device can be asked. A call is answered only when it shows a valid ticket from the server.
 */
public final class PeerServer implements AutoCloseable {

    /** The largest message two devices send each other: a list of chunk ids or one chunk. */
    static final int MAX_MESSAGE_BYTES = 1024 * 1024;

    public static final String PORT_VARIABLE = "NODEFILESYNC_PEER_PORT";
    public static final int DEFAULT_PORT = 7444;
    private static final int LAST_PORT = 65535;

    private static final int MAX_CALLS_PER_CONNECTION = 16;
    private static final int ANNOUNCE_SECONDS = 60;
    private static final int CALL_SECONDS = 10;
    /** Shorter, so that stopping does not wait long for a server that is away. */
    private static final int GOODBYE_SECONDS = 2;

    /** What checking a ticket needs from the server; {@code clockOffsetMillis} is this device's clock minus the server's. */
    private record TicketCheck(TicketVerifier verifier, long clockOffsetMillis) {
    }

    private final int wantedPort;
    private final Channel syncServer;
    private final TDeviceCredentials credentials;
    private final Clock clock;
    private final PrintStream err;
    private final Map<String, HeldChunks> folders = new ConcurrentHashMap<>();
    private final ScheduledExecutorService announcer = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("peer-announce").factory());
    /** Null until the server was reached for the first time; no ticket can be checked before. */
    private volatile TicketCheck ticketCheck;
    /** Null while the port is not open. */
    private volatile Server server;

    /** @param port the port to open; 0 picks a free one */
    public PeerServer(int port, Channel syncServer, TDeviceCredentials credentials, Clock clock, PrintStream err) {
        this.wantedPort = port;
        this.syncServer = syncServer;
        this.credentials = credentials;
        this.clock = clock;
        this.err = err;
    }

    /** The port other devices connect to: the one set in the environment, or the default. */
    public static int portFromEnvironment(UnaryOperator<String> environment) {
        String text = environment.apply(PORT_VARIABLE);
        if (text == null || text.isBlank()) {
            return DEFAULT_PORT;
        }
        int port;
        try {
            port = Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            throw new SettingException(PORT_VARIABLE + " must be a port number, not '" + text + "'");
        }
        if (port < 1 || port > LAST_PORT) {
            throw new SettingException(PORT_VARIABLE + " must be between 1 and " + LAST_PORT + ", not " + port);
        }
        return port;
    }

    /** Opens the port and starts telling the server about it. When the port cannot be opened, prints why and does nothing. */
    public void start() {
        try {
            server = NettyServerBuilder.forPort(wantedPort).maxInboundMessageSize(MAX_MESSAGE_BYTES)
                    .maxConcurrentCallsPerConnection(MAX_CALLS_PER_CONNECTION)
                    .addService(new Calls()).build().start();
        } catch (IOException e) {
            err.println(ErrorCode.PEER_PORT_UNAVAILABLE.in("other devices cannot download from this one: port "
                    + wantedPort + " could not be opened: " + e.getMessage()));
            return;
        }
        announcer.scheduleWithFixedDelay(this::announce, 0, ANNOUNCE_SECONDS, TimeUnit.SECONDS);
    }

    /** The open port. */
    int port() {
        return server.getPort();
    }

    /** Lets other devices ask for the folder's chunks. */
    public void serve(String folderId, HeldChunks chunks) {
        folders.put(folderId, chunks);
    }

    /** Ends {@code serve}, unless the folder has been given other chunks since. */
    public void stopServing(String folderId, HeldChunks chunks) {
        folders.remove(folderId, chunks);
    }

    /** Tells the server that this device stops, and closes the port. */
    @Override
    public void close() {
        if (announcer.isShutdown()) {
            return;
        }
        announcer.shutdown();
        if (server == null) {
            return;
        }
        try {
            // An announcement still on its way would put this device back on the list after the goodbye.
            announcer.awaitTermination(GOODBYE_SECONDS, TimeUnit.SECONDS);
            announcer.shutdownNow();
            sayGoodbye();
            server.shutdownNow();
            server.awaitTermination(CALL_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            server.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void sayGoodbye() {
        try {
            announcePort(0, GOODBYE_SECONDS);
        } catch (StatusRuntimeException e) {
            // The server is away; it drops this device from its list by itself when the announcements stop.
        }
    }

    /** Fetches the ticket key each time, so that a server set up anew is noticed. */
    private void announce() {
        try {
            TGetTicketKeyResponse answer = stub(CALL_SECONDS).getTicketKey(TGetTicketKeyRequest.newBuilder()
                    .setHeader(RequestHeaders.of(credentials, clock)).build());
            ticketCheck = new TicketCheck(
                    new TicketVerifier(answer.getPublicKey().toByteArray(), credentials.getDeviceId()),
                    answer.getClockOffsetMillis());
            announcePort(port(), CALL_SECONDS);
        } catch (RuntimeException e) {
            // Tried again in a minute. The syncs report a server that cannot be reached.
        }
    }

    private void announcePort(int port, int seconds) {
        stub(seconds).announcePeer(TAnnouncePeerRequest.newBuilder()
                .setHeader(RequestHeaders.of(credentials, clock)).setPort(port).build());
    }

    private SyncServiceGrpc.SyncServiceBlockingStub stub(int seconds) {
        return SyncServiceGrpc.newBlockingStub(syncServer).withDeadlineAfter(seconds, TimeUnit.SECONDS);
    }

    /** Throws the refusal when the ticket does not allow reading the folder. */
    private void checkTicket(TSignedTicket ticket, String folderId) {
        TicketCheck check = ticketCheck;
        if (check == null) {
            throw Status.UNAVAILABLE.withDescription("this device has not reached the server yet").asRuntimeException();
        }
        Optional<Refusal> refusal = check.verifier().refusal(ticket, folderId,
                clock.millis() - check.clockOffsetMillis());
        if (refusal.isPresent()) {
            throw RemoteError.of(Status.PERMISSION_DENIED, refusal.get().code(), refusal.get().reason());
        }
    }

    private static String hex(ByteString id) {
        return HexFormat.of().formatHex(id.toByteArray());
    }

    /** The calls other devices make. */
    private final class Calls extends PeerServiceGrpc.PeerServiceImplBase {

        @Override
        public void holdsChunks(THoldsChunksRequest request, StreamObserver<THoldsChunksResponse> answer) {
            answer(answer, () -> {
                checkTicket(request.getTicket(), request.getFolderId());
                List<String> ids = request.getChunkIdsList().stream().map(PeerServer::hex).toList();
                HeldChunks chunks = folders.get(request.getFolderId());
                Set<String> held = chunks == null ? Set.of() : chunks.held(ids);
                return THoldsChunksResponse.newBuilder().addAllHeld(ids.stream().map(held::contains).toList()).build();
            });
        }

        @Override
        public void fetchChunk(TFetchChunkRequest request, StreamObserver<TFetchChunkResponse> answer) {
            answer(answer, () -> {
                checkTicket(request.getTicket(), request.getFolderId());
                HeldChunks chunks = folders.get(request.getFolderId());
                Optional<byte[]> bytes = chunks == null ? Optional.empty() : chunks.read(hex(request.getChunkId()));
                TFetchChunkResponse.Builder response = TFetchChunkResponse.newBuilder().setAvailable(bytes.isPresent());
                bytes.ifPresent(b -> response.setData(ByteString.copyFrom(TransitCodec.compress(b))));
                return response.build();
            });
        }

        private <T> void answer(StreamObserver<T> answer, Supplier<T> work) {
            T response;
            try {
                response = work.get();
            } catch (StatusRuntimeException e) {
                answer.onError(e);
                return;
            }
            answer.onNext(response);
            answer.onCompleted();
        }
    }
}
