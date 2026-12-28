package ro.deiutzentertainment.nodefilesync.cli.peer;

import com.google.protobuf.ByteString;
import io.grpc.Channel;
import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import ro.deiutzentertainment.nodefilesync.cli.RequestHeaders;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.peer.ChunkSource;
import ro.deiutzentertainment.nodefilesync.core.transfer.TransitCodec;
import ro.deiutzentertainment.nodefilesync.proto.PeerServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TFetchChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TFetchChunkResponse;
import ro.deiutzentertainment.nodefilesync.proto.TGetPeerTicketRequest;
import ro.deiutzentertainment.nodefilesync.proto.THoldsChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.THoldsChunksResponse;
import ro.deiutzentertainment.nodefilesync.proto.TListPeersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPeer;
import ro.deiutzentertainment.nodefilesync.proto.TSignedTicket;

import java.net.InetSocketAddress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** The other devices that can be asked for chunks of one folder, with the connections to them. */
public final class PeerSources implements AutoCloseable {

    /** Chunk ids in one question, well below the largest message. */
    private static final int IDS_PER_QUESTION = 10_000;
    /** Tickets are valid for 15 minutes; a new one is fetched well before that. */
    private static final Duration TICKET_USE = Duration.ofMinutes(10);
    private static final int ASK_SECONDS = 5;
    private static final int FETCH_SECONDS = 30;

    private final Channel server;
    private final TDeviceCredentials credentials;
    private final Clock clock;
    private final String folderId;
    private final List<Peer> peers = new ArrayList<>();

    private PeerSources(Channel server, TDeviceCredentials credentials, Clock clock, String folderId) {
        this.server = server;
        this.credentials = credentials;
        this.clock = clock;
        this.folderId = folderId;
    }

    /** Asks the server which devices serve the folder now. No devices are found when it does not answer. */
    public static PeerSources find(Channel server, TDeviceCredentials credentials, Clock clock, String folderId) {
        PeerSources found = new PeerSources(server, credentials, clock, folderId);
        try {
            found.syncServer().listPeers(TListPeersRequest.newBuilder()
                            .setHeader(RequestHeaders.of(credentials, clock)).setFolderId(folderId).build())
                    .getPeersList().forEach(peer -> found.peers.add(found.new Peer(peer)));
        } catch (StatusRuntimeException e) {
            // Other devices only help; the sync goes on with the server and reports its errors there.
        }
        return found;
    }

    public List<ChunkSource> sources() {
        return List.copyOf(peers);
    }

    @Override
    public void close() {
        peers.forEach(peer -> peer.channel.shutdownNow());
    }

    private SyncServiceGrpc.SyncServiceBlockingStub syncServer() {
        return SyncServiceGrpc.newBlockingStub(server).withDeadlineAfter(ASK_SECONDS, TimeUnit.SECONDS);
    }

    private static ByteString bytes(String chunkId) {
        return ByteString.copyFrom(HexFormat.of().parseHex(chunkId));
    }

    /** One other device. It connects when it is first asked. */
    private final class Peer implements ChunkSource {
        private final TPeer peer;
        private final ManagedChannel channel;
        private TSignedTicket ticket;
        private Instant ticketFrom;

        Peer(TPeer peer) {
            this.peer = peer;
            this.channel = NettyChannelBuilder.forAddress(new InetSocketAddress(peer.getAddress(), peer.getPort()))
                    .usePlaintext().maxInboundMessageSize(PeerServer.MAX_MESSAGE_BYTES).build();
        }

        @Override
        public String name() {
            return peer.getName();
        }

        @Override
        public Set<String> held(Collection<String> chunkIds) {
            List<String> ids = List.copyOf(chunkIds);
            Set<String> held = new HashSet<>();
            for (int from = 0; from < ids.size(); from += IDS_PER_QUESTION) {
                List<String> asked = ids.subList(from, Math.min(from + IDS_PER_QUESTION, ids.size()));
                THoldsChunksResponse answer = device(ASK_SECONDS).holdsChunks(THoldsChunksRequest.newBuilder()
                        .setTicket(ticket()).setFolderId(folderId)
                        .addAllChunkIds(asked.stream().map(PeerSources::bytes).toList()).build());
                for (int i = 0; i < asked.size(); i++) {
                    if (answer.getHeld(i)) {
                        held.add(asked.get(i));
                    }
                }
            }
            return held;
        }

        @Override
        public Optional<byte[]> fetch(String chunkId) {
            TFetchChunkResponse answer = device(FETCH_SECONDS).fetchChunk(TFetchChunkRequest.newBuilder()
                    .setTicket(ticket()).setFolderId(folderId).setChunkId(bytes(chunkId)).build());
            return answer.getAvailable()
                    ? Optional.of(TransitCodec.decompress(answer.getData().toByteArray(), ChunkerVersion.V1.maxChunkSize()))
                    : Optional.empty();
        }

        private PeerServiceGrpc.PeerServiceBlockingStub device(int seconds) {
            return PeerServiceGrpc.newBlockingStub(channel).withDeadlineAfter(seconds, TimeUnit.SECONDS);
        }

        /** The current ticket for this device, or a new one when there is none or it gets old. */
        private synchronized TSignedTicket ticket() {
            Instant now = clock.instant();
            if (ticket == null || now.isBefore(ticketFrom) || now.isAfter(ticketFrom.plus(TICKET_USE))) {
                ticket = syncServer().getPeerTicket(TGetPeerTicketRequest.newBuilder()
                        .setHeader(RequestHeaders.of(credentials, clock)).setFolderId(folderId)
                        .setServingDeviceId(peer.getDeviceId()).build()).getTicket();
                ticketFrom = now;
            }
            return ticket;
        }
    }
}
