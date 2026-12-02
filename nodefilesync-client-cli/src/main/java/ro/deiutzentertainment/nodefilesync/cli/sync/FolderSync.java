package ro.deiutzentertainment.nodefilesync.cli.sync;

import com.google.protobuf.ByteString;
import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.datastorage.LockTimeoutException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.core.manifest.UnreadableRootException;
import ro.deiutzentertainment.nodefilesync.core.transfer.TransitCodec;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TPushRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPushResponse;
import ro.deiutzentertainment.nodefilesync.proto.TQueryMissingChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.TRefusedPath;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkResponse;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Sends one folder's added and changed entries to the server: scans it, uploads only the chunks
 * the server lacks, then pushes the changed entries. Chunks the server already verified are kept
 * there, so a sync that was cut off continues where it stopped the next time it runs.
 */
public final class FolderSync {

    /** The file in a folder's client state that holds the entries the server last accepted. */
    public static final String LAST_SENT_FILE = "last-sent.pb";

    private static final long CALL_SECONDS = 60;
    private static final int MAX_PUSH_ATTEMPTS = 5;

    /** Told how many bytes of the chunks to upload have been sent so far. */
    public interface Progress {
        void sent(long doneBytes, long totalBytes);
    }

    /** What a sync did, for the command to report. */
    public record Outcome(long version, int entriesSent, long bytesUploaded, List<RefusedEntry> refusedHere,
                          List<RefusedEntry> refusedByServer, boolean serverCopyIncomplete) {
    }

    /** A sync that could not finish; the message is meant for the person running it. */
    public static final class SyncException extends Exception {
        public SyncException(String message) {
            super(message);
        }
    }

    private record ChunkSource(Path file, long offset, int length) {
    }

    private final SyncServiceGrpc.SyncServiceBlockingStub stub;
    private final SyncServiceGrpc.SyncServiceStub async;
    private final TDeviceCredentials credentials;
    private final StateDirectory state;

    public FolderSync(ManagedChannel channel, TDeviceCredentials credentials, Path stateRoot) {
        this.stub = SyncServiceGrpc.newBlockingStub(channel);
        this.async = SyncServiceGrpc.newStub(channel);
        this.credentials = credentials;
        this.state = new StateDirectory(stateRoot);
    }

    public Outcome sync(FolderRecord folder, Progress progress) throws SyncException, IOException {
        try (StateLock ignored = StateLock.acquire(state.folderDir(folder.id()), Duration.ZERO)) {
            return run(folder, progress);
        } catch (LockTimeoutException e) {
            throw new SyncException("a sync of '" + folder.name() + "' is already running");
        }
    }

    private Outcome run(FolderRecord folder, Progress progress) throws SyncException, IOException {
        Path lastSentFile = state.folderFile(folder.id(), LAST_SENT_FILE);
        Map<String, TFileMetadata> lastSent = byPath(readManifest(lastSentFile));

        ManifestBuilder builder = new ManifestBuilder(folder.localPath(), ChunkerVersion.current(), lastSent.keySet());
        TMetadata scanned;
        try {
            scanned = builder.build();
        } catch (UnreadableRootException e) {
            throw new SyncException(e.getMessage());
        }
        ExcludeMatcher excludes = ExcludeMatcher.compile(folder.excludes(), CaseSensitivity.forCurrentOs());
        Map<String, TFileMetadata> local = new LinkedHashMap<>();
        for (TFileMetadata f : scanned.getFilesList()) {
            String path = relativePath(f);
            boolean dir = f.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY;
            boolean link = f.getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK;
            if (FolderMarkerFile.isMarkerPath(path) || excludes.isExcluded(path, dir, link)) {
                continue;
            }
            local.put(path, f.toBuilder().setId("").build());
        }

        TMetadata server = serverManifest(folder);
        Map<String, TFileMetadata> onServer = byPath(server);
        List<TFileMetadata> changed = new ArrayList<>();
        for (Map.Entry<String, TFileMetadata> e : local.entrySet()) {
            if (!e.getValue().equals(lastSent.get(e.getKey())) || !onServer.containsKey(e.getKey())) {
                changed.add(e.getValue());
            }
        }

        Map<String, ChunkSource> sources = chunkSources(folder.localPath(), changed);
        long uploaded = 0;
        if (!sources.isEmpty()) {
            List<String> missing = stub().queryMissingChunks(TQueryMissingChunksRequest.newBuilder()
                    .setHeader(header()).setFolderId(folder.id()).addAllChunkIds(sources.keySet()).build())
                    .getMissingChunkIdsList();
            uploaded += upload(folder, missing, sources, progress);
        }

        TMetadata proposal = TMetadata.newBuilder().setId(folder.id()).setChunkerVersion(ChunkerVersion.current().id())
                .addAllFiles(changed).build();
        long base = server.getVersion();
        TPushResponse response = null;
        for (int attempt = 0; attempt < MAX_PUSH_ATTEMPTS; attempt++) {
            response = stub().push(TPushRequest.newBuilder().setHeader(header()).setFolderId(folder.id())
                    .setBaseVersion(base).setManifest(proposal).build());
            if (response.getAccepted() && response.getMissingChunkIdsCount() == 0) {
                break;
            }
            if (response.getMissingChunkIdsCount() > 0) {
                uploaded += upload(folder, response.getMissingChunkIdsList(), sources, progress);
                base = response.getAccepted() ? response.getNewVersion() : base;
            } else if (response.hasCurrentManifest()) {
                base = response.getCurrentManifest().getVersion();
            }
        }
        if (!response.getAccepted()) {
            throw new SyncException("the server kept changing while '" + folder.name() + "' was sent; sync again");
        }

        List<RefusedEntry> refusedByServer = new ArrayList<>();
        Set<String> refusedPaths = new java.util.HashSet<>();
        for (TRefusedPath r : response.getRefusedList()) {
            refusedByServer.add(new RefusedEntry(r.getPath(), r.getReason()));
            refusedPaths.add(r.getPath());
        }
        Map<String, TFileMetadata> sent = new LinkedHashMap<>(lastSent);
        sent.keySet().retainAll(local.keySet());
        for (TFileMetadata f : changed) {
            if (!refusedPaths.contains(relativePath(f))) {
                sent.put(relativePath(f), f);
            }
        }
        AtomicFiles.writeAtomic(lastSentFile, TMetadata.newBuilder().setId(folder.id())
                .setVersion(response.getNewVersion()).addAllFiles(sent.values()).build().toByteArray());

        return new Outcome(response.getNewVersion(), changed.size() - refusedByServer.size(), uploaded,
                builder.refusedEntries(), refusedByServer,
                response.getServerCopyIncomplete() || response.getMissingChunkIdsCount() > 0);
    }

    private TMetadata serverManifest(FolderRecord folder) {
        TGetManifestRequest get = TGetManifestRequest.newBuilder().setHeader(header()).setFolderId(folder.id()).build();
        try {
            return stub().getManifest(get).getManifest();
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() != Status.Code.NOT_FOUND) {
                throw e;
            }
        }
        stub().createFolder(TCreateFolderRequest.newBuilder().setHeader(header()).setFolderId(folder.id())
                .setName(folder.name()).build());
        return stub().getManifest(get.toBuilder().setHeader(header()).build()).getManifest();
    }

    private long upload(FolderRecord folder, List<String> ids, Map<String, ChunkSource> sources, Progress progress)
            throws SyncException, IOException {
        long total = 0;
        for (String id : ids) {
            ChunkSource s = sources.get(id);
            if (s == null) {
                throw new SyncException("the server asked for a chunk '" + folder.name() + "' does not have; sync again");
            }
            total += s.length();
        }
        long done = 0;
        progress.sent(0, total);
        for (String id : ids) {
            ChunkSource s = sources.get(id);
            byte[] bytes = read(s);
            if (!sha256Hex(bytes).equals(id)) {
                throw new SyncException(folder.localPath().relativize(s.file()) + " changed while '" + folder.name()
                        + "' was being sent; sync again");
            }
            send(folder.id(), id, TransitCodec.compress(bytes));
            done += s.length();
            progress.sent(done, total);
        }
        return done;
    }

    private void send(String folderId, String chunkId, byte[] compressed) throws IOException {
        CompletableFuture<TUploadChunkResponse> done = new CompletableFuture<>();
        StreamObserver<TUploadChunkRequest> out = async.withDeadlineAfter(CALL_SECONDS, TimeUnit.SECONDS)
                .uploadChunk(new StreamObserver<>() {
                    @Override
                    public void onNext(TUploadChunkResponse value) {
                        done.complete(value);
                    }

                    @Override
                    public void onError(Throwable t) {
                        done.completeExceptionally(t);
                    }

                    @Override
                    public void onCompleted() {
                        done.complete(TUploadChunkResponse.getDefaultInstance());
                    }
                });
        out.onNext(TUploadChunkRequest.newBuilder().setHeader(header()).setFolderId(folderId).setChunkId(chunkId)
                .setData(ByteString.copyFrom(compressed)).build());
        out.onCompleted();
        try {
            done.get(CALL_SECONDS + 5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof StatusRuntimeException s) {
                throw s;
            }
            throw new IOException(e.getCause());
        } catch (TimeoutException e) {
            throw new StatusRuntimeException(Status.DEADLINE_EXCEEDED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("interrupted while sending a chunk", e);
        }
    }

    private SyncServiceGrpc.SyncServiceBlockingStub stub() {
        return stub.withDeadlineAfter(CALL_SECONDS, TimeUnit.SECONDS);
    }

    private TRequestHeader header() {
        return TRequestHeader.newBuilder().setDeviceId(credentials.getDeviceId())
                .setDeviceSecret(credentials.getDeviceSecret()).setDeviceTimeMillis(System.currentTimeMillis())
                .setProtocolVersion(ProtocolVersion.CURRENT).build();
    }

    /** Where each chunk of the given files starts in its file, by chunk id. */
    private static Map<String, ChunkSource> chunkSources(Path root, List<TFileMetadata> files) {
        Map<String, ChunkSource> sources = new LinkedHashMap<>();
        for (TFileMetadata f : files) {
            if (f.getEntryType() != EEntryType.E_ENTRY_TYPE_FILE) {
                continue;
            }
            Path file = root.resolve(relativePath(f));
            long offset = 0;
            for (TFileChunkMetadata c : f.getChunksList()) {
                sources.putIfAbsent(c.getId(), new ChunkSource(file, offset, (int) c.getLength()));
                offset += c.getLength();
            }
        }
        return sources;
    }

    private static byte[] read(ChunkSource s) throws IOException {
        byte[] bytes = new byte[s.length()];
        try (RandomAccessFile in = new RandomAccessFile(s.file().toFile(), "r")) {
            if (in.length() < s.offset() + s.length()) {
                return new byte[0];
            }
            in.seek(s.offset());
            in.readFully(bytes);
        }
        return bytes;
    }

    private static TMetadata readManifest(Path file) throws IOException {
        byte[] bytes = AtomicFiles.readOrEmpty(file);
        return bytes.length == 0 ? TMetadata.getDefaultInstance() : TMetadata.parseFrom(bytes);
    }

    private static Map<String, TFileMetadata> byPath(TMetadata manifest) {
        Map<String, TFileMetadata> map = new HashMap<>();
        for (TFileMetadata f : manifest.getFilesList()) {
            map.put(relativePath(f), f);
        }
        return map;
    }

    /** The entry's path from the folder root, with {@code /} between parts. */
    static String relativePath(TFileMetadata f) {
        return f.getFolderPath().isEmpty() ? f.getNameWithExtension()
                : f.getFolderPath() + "/" + f.getNameWithExtension();
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
