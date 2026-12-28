package ro.deiutzentertainment.nodefilesync.server;

import io.grpc.ServerInterceptors;
import io.grpc.ServerServiceDefinition;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.ShareRetired;
import ro.deiutzentertainment.nodefilesync.core.ShareStopped;
import ro.deiutzentertainment.nodefilesync.core.apply.InsufficientDiskSpaceException;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.core.transfer.TransitCodec;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TAnnouncePeerRequest;
import ro.deiutzentertainment.nodefilesync.proto.TAnnouncePeerResponse;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderResponse;
import ro.deiutzentertainment.nodefilesync.proto.TDeletionNotesRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDeletionNotesResponse;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceNotesWaiting;
import ro.deiutzentertainment.nodefilesync.proto.TFolderNotesWaiting;
import ro.deiutzentertainment.nodefilesync.proto.TDownloadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDownloadChunkResponse;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFolderSummary;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestResponse;
import ro.deiutzentertainment.nodefilesync.proto.TGetPeerTicketRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetPeerTicketResponse;
import ro.deiutzentertainment.nodefilesync.proto.TGetTicketKeyRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetTicketKeyResponse;
import ro.deiutzentertainment.nodefilesync.proto.TLeaveFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TLeaveFolderResponse;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersResponse;
import ro.deiutzentertainment.nodefilesync.proto.TListPeersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListPeersResponse;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TPeer;
import ro.deiutzentertainment.nodefilesync.proto.TPushRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPushResponse;
import ro.deiutzentertainment.nodefilesync.proto.TQueryMissingChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.TQueryMissingChunksResponse;
import ro.deiutzentertainment.nodefilesync.proto.TRefusedPath;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkResponse;

import com.google.protobuf.ByteString;

import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.Optional;
import java.util.LinkedHashSet;
import java.util.Set;

/** The server's side of the sync protocol. Calls not implemented here answer UNIMPLEMENTED. */
public final class SyncServiceImpl extends SyncServiceGrpc.SyncServiceImplBase {

    /** The most compressed bytes one chunk upload may carry, well above any real chunk. */
    static final int MAX_UPLOAD_BYTES = 2 * ChunkerVersion.current().maxChunkSize() + 64 * 1024;

    private static final int MAX_PORT = 65_535;

    private final DeviceRegistry registry;
    private final ServerState state;
    private final Coordinator coordinator;
    private final ShareJoiner joiner;
    private final ChunkStore store;
    private final ShareWriter writer;
    private final TicketSigner tickets;
    private final PeerDirectory peers;
    private final Duration clockWarning;

    /** The default clock offset that raises a warning. */
    public static final Duration DEFAULT_CLOCK_WARNING = Duration.ofMinutes(5);

    /** The most compressed bytes one download message carries. */
    static final int DOWNLOAD_PART_BYTES = 256 * 1024;

    public SyncServiceImpl(DeviceRegistry registry, ServerState state, Coordinator coordinator, ShareJoiner joiner,
                           ChunkStore store, ShareWriter writer, TicketSigner tickets,
                           PeerDirectory peers) {
        this(registry, state, coordinator, joiner, store, writer, tickets, peers, DEFAULT_CLOCK_WARNING);
    }

    /** @param clockWarning a device clock offset larger than this, either way, is shown as a warning */
    public SyncServiceImpl(DeviceRegistry registry, ServerState state, Coordinator coordinator, ShareJoiner joiner,
                           ChunkStore store, ShareWriter writer, TicketSigner tickets, PeerDirectory peers,
                           Duration clockWarning) {
        this.clockWarning = clockWarning;
        this.registry = registry;
        this.state = state;
        this.coordinator = coordinator;
        this.joiner = joiner;
        this.store = store;
        this.writer = writer;
        this.tickets = tickets;
        this.peers = peers;
    }

    /** The service with every call except Enroll checked by {@link AuthInterceptor}, and with callers' addresses. */
    public static ServerServiceDefinition withAuthentication(SyncServiceImpl service, DeviceRegistry registry) {
        return ServerInterceptors.intercept(service, new AuthInterceptor(registry), new CallerAddress());
    }

    @Override
    public void enroll(TEnrollRequest request, StreamObserver<TEnrollResponse> response) {
        if (refuseVersion(request.getProtocolVersion(), response)) {
            return;
        }
        try {
            DeviceRegistry.Enrollment e = registry.enroll(request.getEnrollmentToken(), request.getRequestedName());
            response.onNext(TEnrollResponse.newBuilder().setDeviceId(e.deviceId()).setDeviceSecret(e.secret()).build());
            response.onCompleted();
        } catch (EnrollmentException e) {
            Status status = e.code() == ErrorCode.TOKEN_REFUSED ? Status.PERMISSION_DENIED : Status.INVALID_ARGUMENT;
            response.onError(RemoteError.of(status, e.code(), e.getMessage()));
        }
    }

    @Override
    public void listFolders(TListFoldersRequest request, StreamObserver<TListFoldersResponse> response) {
        if (refuseVersion(request.getHeader(), response)) {
            return;
        }
        TListFoldersResponse.Builder b = TListFoldersResponse.newBuilder()
                .setClockOffsetMillis(clockOffsetMillis(request.getHeader())).setClockWarningMillis(clockWarning.toMillis());
        for (TServerFolder f : state.folders()) {
            long size = state.manifest(f.getFolderId()).getFilesList().stream()
                    .filter(e -> e.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE && !e.getDeleted())
                    .mapToLong(TFileMetadata::getSize).sum();
            b.addFolders(TFolderSummary.newBuilder().setFolderId(f.getFolderId()).setName(f.getName())
                    .setSizeBytes(size));
        }
        response.onNext(b.build());
        response.onCompleted();
    }

    @Override
    public void listDeletionNotes(TDeletionNotesRequest request, StreamObserver<TDeletionNotesResponse> response) {
        if (refuseVersion(request.getHeader(), response)) {
            return;
        }
        TDeletionNotesResponse.Builder b = TDeletionNotesResponse.newBuilder();
        for (TServerFolder f : state.folders()) {
            TFolderNotesWaiting.Builder folder = TFolderNotesWaiting.newBuilder().setFolderId(f.getFolderId())
                    .setName(f.getName());
            coordinator.notesWaiting(f.getFolderId()).forEach((deviceId, count) -> folder.addDevices(
                    TDeviceNotesWaiting.newBuilder().setDeviceId(deviceId).setNotes(count)
                            .setDeviceName(registry.device(deviceId).map(d -> d.getName()).orElse(deviceId))));
            if (folder.getDevicesCount() > 0) {
                b.addFolders(folder);
            }
        }
        response.onNext(b.build());
        response.onCompleted();
    }

    @Override
    public void leaveFolder(TLeaveFolderRequest request, StreamObserver<TLeaveFolderResponse> response) {
        if (refuseVersion(request.getHeader(), response)) {
            return;
        }
        coordinator.leave(request.getFolderId(), request.getHeader().getDeviceId());
        response.onNext(TLeaveFolderResponse.getDefaultInstance());
        response.onCompleted();
    }

    @Override
    public void createFolder(TCreateFolderRequest request, StreamObserver<TCreateFolderResponse> response) {
        if (refuseVersion(request.getHeader(), response)) {
            return;
        }
        JoinResult r = joiner.join(request.getName(), request.getHeader().getDeviceId(), request.getFolderId());
        if (r.refusal() != null) {
            response.onError(RemoteError.of(Status.FAILED_PRECONDITION, r.refusal().code(), r.refusal().reason()));
            return;
        }
        response.onNext(TCreateFolderResponse.getDefaultInstance());
        response.onCompleted();
    }

    @Override
    public void getManifest(TGetManifestRequest request, StreamObserver<TGetManifestResponse> response) {
        if (refuseVersion(request.getHeader(), response) || refuseUnknown(request.getFolderId(), response)) {
            return;
        }
        if (request.getVersionOnly()) {
            response.onNext(TGetManifestResponse.newBuilder().setManifest(TMetadata.newBuilder()
                    .setId(request.getFolderId()).setVersion(state.manifestVersion(request.getFolderId()))).build());
            response.onCompleted();
            return;
        }
        if (request.getReportsState() && coordinator.reportState(request.getFolderId(),
                request.getHeader().getDeviceId(), request.getAppliedVersion(), request.getRejoining())
                == Coordinator.StateCheck.LOST_STATE) {
            response.onError(RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.DEVICE_STATE_LOST,
                    "this device lost its state for the share:"
                    + " the server holds a newer version than the one this device reports. Remove the folder here,"
                    + " then join it again into an empty folder (copy out unsent work first)"));
            return;
        }
        TMetadata manifest = state.manifest(request.getFolderId());
        TGetManifestResponse.Builder answer = TGetManifestResponse.newBuilder().setManifest(manifest)
                .setClockOffsetMillis(clockOffsetMillis(request.getHeader()))
                .setClockWarningMillis(clockWarning.toMillis());
        for (TFileMetadata entry : manifest.getFilesList()) {
            String by = entry.getDeletedBy();
            if (entry.getDeleted() && !by.isEmpty() && !answer.containsDeviceNames(by)) {
                answer.putDeviceNames(by, registry.device(by).map(d -> d.getName()).orElse(by));
            }
        }
        response.onNext(answer.build());
        response.onCompleted();
    }

    /** Sends one chunk, compressed, in parts; it comes from the uploaded chunks or the share's files. */
    @Override
    public void downloadChunk(TDownloadChunkRequest request, StreamObserver<TDownloadChunkResponse> response) {
        if (refuseVersion(request.getHeader(), response) || refuseUnknown(request.getFolderId(), response)) {
            return;
        }
        if (writer.isStopped(request.getFolderId())) {
            response.onError(RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.SHARE_STOPPED,
                    ShareStopped.DESCRIPTION));
            return;
        }
        Optional<byte[]> raw = writer.readChunk(request.getFolderId(), request.getChunkId());
        if (raw.isEmpty()) {
            response.onError(RemoteError.of(Status.NOT_FOUND, ErrorCode.CHUNK_NOT_ON_SERVER,
                    "the server does not hold chunk " + request.getChunkId() + " any more; sync again later"));
            return;
        }
        byte[] compressed = TransitCodec.compress(raw.get());
        for (int from = 0; from < compressed.length; from += DOWNLOAD_PART_BYTES) {
            int length = Math.min(DOWNLOAD_PART_BYTES, compressed.length - from);
            response.onNext(TDownloadChunkResponse.newBuilder().setData(ByteString.copyFrom(compressed, from, length))
                    .build());
        }
        response.onCompleted();
    }

    /** Issues a ticket for reading a share's chunks from another device; both devices must hold the share. */
    @Override
    public void getPeerTicket(TGetPeerTicketRequest request, StreamObserver<TGetPeerTicketResponse> response) {
        if (refuseVersion(request.getHeader(), response) || refuseUnknown(request.getFolderId(), response)) {
            return;
        }
        String folderId = request.getFolderId();
        String requesterId = request.getHeader().getDeviceId();
        String servingDeviceId = request.getServingDeviceId();
        if (!coordinator.isMember(folderId, requesterId) || !coordinator.isMember(folderId, servingDeviceId)) {
            response.onError(RemoteError.of(Status.PERMISSION_DENIED, ErrorCode.TICKET_NOT_ISSUED,
                    "both devices must have joined the share"));
            return;
        }
        response.onNext(TGetPeerTicketResponse.newBuilder()
                .setTicket(tickets.issue(requesterId, servingDeviceId, folderId)).build());
        response.onCompleted();
    }

    @Override
    public void getTicketKey(TGetTicketKeyRequest request, StreamObserver<TGetTicketKeyResponse> response) {
        if (refuseVersion(request.getHeader(), response)) {
            return;
        }
        response.onNext(TGetTicketKeyResponse.newBuilder()
                .setPublicKey(ByteString.copyFrom(tickets.publicKey()))
                .setClockOffsetMillis(clockOffsetMillis(request.getHeader())).build());
        response.onCompleted();
    }

    @Override
    public void queryMissingChunks(TQueryMissingChunksRequest request,
                                   StreamObserver<TQueryMissingChunksResponse> response) {
        if (refuseVersion(request.getHeader(), response) || refuseUnknown(request.getFolderId(), response)) {
            return;
        }
        String folderId = request.getFolderId();
        Set<String> missing = new LinkedHashSet<>();
        for (String id : request.getChunkIdsList()) {
            if (!holds(folderId, id)) {
                missing.add(id);
            }
        }
        response.onNext(TQueryMissingChunksResponse.newBuilder().addAllMissingChunkIds(missing).build());
        response.onCompleted();
    }

    @Override
    public StreamObserver<TUploadChunkRequest> uploadChunk(StreamObserver<TUploadChunkResponse> response) {
        return new StreamObserver<>() {
            private final ByteArrayOutputStream data = new ByteArrayOutputStream();
            private String folderId;
            private String chunkId;
            private boolean failed;

            @Override
            public void onNext(TUploadChunkRequest part) {
                if (failed) {
                    return;
                }
                if (folderId == null) {
                    if (refuseVersion(part.getHeader(), response)) {
                        failed = true;
                        return;
                    }
                    folderId = part.getFolderId();
                    chunkId = part.getChunkId();
                } else if (!folderId.equals(part.getFolderId()) || !chunkId.equals(part.getChunkId())) {
                    fail(Status.INVALID_ARGUMENT, ErrorCode.UPLOAD_INVALID, "one upload carries one chunk");
                    return;
                }
                if (data.size() + part.getData().size() > MAX_UPLOAD_BYTES) {
                    fail(Status.INVALID_ARGUMENT, ErrorCode.UPLOAD_INVALID,
                            "chunk " + chunkId + " is larger than any chunk can be");
                    return;
                }
                data.writeBytes(part.getData().toByteArray());
            }

            @Override
            public void onError(Throwable t) {
                failed = true;
            }

            @Override
            public void onCompleted() {
                if (failed) {
                    return;
                }
                if (folderId == null) {
                    fail(Status.INVALID_ARGUMENT, ErrorCode.UPLOAD_INVALID, "the upload carried no chunk");
                    return;
                }
                if (refuseUnknown(folderId, response)) {
                    return;
                }
                byte[] raw;
                try {
                    raw = TransitCodec.decompress(data.toByteArray(), ChunkerVersion.current().maxChunkSize());
                } catch (TransitCodec.CorruptedTransitDataException | TransitCodec.TransitSizeLimitExceededException e) {
                    fail(Status.INVALID_ARGUMENT, ErrorCode.CHUNK_DAMAGED,
                            "chunk " + chunkId + " could not be read: " + e.getMessage());
                    return;
                }
                try {
                    if (!store.put(folderId, chunkId, raw)) {
                        fail(Status.INVALID_ARGUMENT, ErrorCode.CHUNK_DAMAGED,
                                "chunk " + chunkId + " does not match its content");
                        return;
                    }
                } catch (InsufficientDiskSpaceException e) {
                    fail(Status.RESOURCE_EXHAUSTED, ErrorCode.SERVER_DISK_FULL,
                            "the server disk is full; free space on the server, then sync again");
                    return;
                } catch (RuntimeException e) {
                    fail(Status.INTERNAL, ErrorCode.SERVER_STORE_FAILED,
                            "the server could not store chunk " + chunkId + ": " + e.getMessage());
                    return;
                }
                response.onNext(TUploadChunkResponse.newBuilder().setStored(true).build());
                response.onCompleted();
            }

            private void fail(Status status, ErrorCode code, String message) {
                failed = true;
                response.onError(RemoteError.of(status, code, message));
            }
        };
    }

    @Override
    public void push(TPushRequest request, StreamObserver<TPushResponse> response) {
        if (refuseVersion(request.getHeader(), response)) {
            return;
        }
        String folderId = request.getFolderId();
        PushResult r = coordinator.push(folderId, request.getHeader().getDeviceId(), request.getBaseVersion(),
                request.getManifest(), id -> holds(folderId, id));
        TPushResponse.Builder b = TPushResponse.newBuilder();
        switch (r.outcome()) {
            case ACCEPTED -> {
                b.setAccepted(true).setNewVersion(r.newVersion());
                for (RefusedEntry e : r.refusedEntries()) {
                    b.addRefused(TRefusedPath.newBuilder().setPath(e.relativePath()).setReason(e.reason()));
                }
                ShareWriter.Result written = writer.materialize(folderId);
                b.setServerCopyIncomplete(!written.complete()).addAllMissingChunkIds(written.missingChunkIds());
            }
            case STALE_BASE -> b.setNewVersion(r.newVersion()).setCurrentManifest(r.currentManifest());
            case MISSING_CHUNKS -> b.addAllMissingChunkIds(r.missingChunkIds());
            case UNKNOWN_FOLDER -> {
                response.onError(unknown(folderId));
                return;
            }
            case WRONG_CHUNKER_VERSION -> {
                response.onError(RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.CHUNKER_VERSION,
                        "the manifest was built with chunker version "
                        + request.getManifest().getChunkerVersion() + ", which this share does not use;"
                        + " update NodeFileSync on this device"));
                return;
            }
            case RETRY_LATER -> {
                response.onError(RemoteError.of(Status.UNAVAILABLE, ErrorCode.SHARE_BEING_MOVED,
                        "the share is being moved on the server; try again in a moment"));
                return;
            }
        }
        response.onNext(b.build());
        response.onCompleted();
    }

    @Override
    public void announcePeer(TAnnouncePeerRequest request, StreamObserver<TAnnouncePeerResponse> response) {
        if (refuseVersion(request.getHeader(), response)) {
            return;
        }
        String deviceId = request.getHeader().getDeviceId();
        Optional<String> address = CallerAddress.current();
        if (address.isPresent() && request.getPort() > 0 && request.getPort() <= MAX_PORT) {
            peers.announce(deviceId, address.get(), request.getPort());
        } else {
            peers.withdraw(deviceId);
        }
        response.onNext(TAnnouncePeerResponse.getDefaultInstance());
        response.onCompleted();
    }

    @Override
    public void listPeers(TListPeersRequest request, StreamObserver<TListPeersResponse> response) {
        String folderId = request.getFolderId();
        if (refuseVersion(request.getHeader(), response) || refuseUnknown(folderId, response)) {
            return;
        }
        String deviceId = request.getHeader().getDeviceId();
        if (!coordinator.isMember(folderId, deviceId)) {
            response.onError(RemoteError.of(Status.PERMISSION_DENIED, ErrorCode.TICKET_NOT_ISSUED,
                    "this device has not joined the share"));
            return;
        }
        TListPeersResponse.Builder b = TListPeersResponse.newBuilder();
        for (PeerDirectory.Peer peer : peers.online()) {
            if (!peer.deviceId().equals(deviceId) && coordinator.isMember(folderId, peer.deviceId())) {
                String name = registry.device(peer.deviceId()).map(d -> d.getName()).orElse(peer.deviceId());
                b.addPeers(TPeer.newBuilder().setDeviceId(peer.deviceId()).setName(name)
                        .setAddress(peer.address()).setPort(peer.port()));
            }
        }
        response.onNext(b.build());
        response.onCompleted();
    }

    /** The calling device's clock minus the server's, as measured on this call. */
    private long clockOffsetMillis(TRequestHeader header) {
        return registry.device(header.getDeviceId()).map(d -> d.getClockOffsetMillis()).orElse(0L);
    }

    private boolean holds(String folderId, String chunkId) {
        return store.has(folderId, chunkId) || writer.filesHoldChunk(folderId, chunkId);
    }

    private boolean refuseUnknown(String folderId, StreamObserver<?> response) {
        if (state.folder(folderId).isPresent()) {
            return false;
        }
        response.onError(unknown(folderId));
        return true;
    }

    private RuntimeException unknown(String folderId) {
        if (state.isRetired(folderId)) {
            return RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.SHARE_ENDED, ShareRetired.DESCRIPTION);
        }
        return RemoteError.of(Status.NOT_FOUND, ErrorCode.SHARE_NOT_FOUND,
                "the server has no share with id " + folderId);
    }

    private static boolean refuseVersion(TRequestHeader header, StreamObserver<?> response) {
        return refuseVersion(header.getProtocolVersion(), response);
    }

    private static boolean refuseVersion(int version, StreamObserver<?> response) {
        if (ProtocolVersion.isSupported(version)) {
            return false;
        }
        response.onError(RemoteError.of(Status.FAILED_PRECONDITION, ErrorCode.PROTOCOL_VERSION, "protocol version "
                + version
                + " is not supported by this server (it speaks " + ProtocolVersion.CURRENT
                + "); update NodeFileSync on this device"));
        return true;
    }
}
