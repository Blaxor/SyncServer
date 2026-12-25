package ro.deiutzentertainment.nodefilesync.server;

import com.google.protobuf.ByteString;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.transfer.TransitCodec;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDownloadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDownloadChunkResponse;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestResponse;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TPushRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPushResponse;
import ro.deiutzentertainment.nodefilesync.proto.TQueryMissingChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkResponse;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncServiceFilesTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path device;
    private Path files;
    private ServerState state;
    private ChunkStore store;
    private Coordinator coordinator;
    private AtomicLong freeBytes;
    private Server server;
    private ManagedChannel channel;
    private SyncServiceGrpc.SyncServiceBlockingStub stub;
    private SyncServiceGrpc.SyncServiceStub async;
    private TRequestHeader header;
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));

    @BeforeEach
    void setUp() throws Exception {
        device = Files.createDirectories(tmp.resolve("device"));
        files = Files.createDirectories(tmp.resolve("files"));
        DeviceRegistry registry = new DeviceRegistry(tmp.resolve("registry"), clock);
        state = new ServerState(tmp.resolve("state"));
        ServerFolderPathRules rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        AlertLog alerts = new AlertLog();
        freeBytes = new AtomicLong(Long.MAX_VALUE);
        FreeSpace space = path -> freeBytes.get();
        store = new ChunkStore(rules, space);
        coordinator = new Coordinator(state);
        ShareWriter writer = new ShareWriter(state, new ServerIndex(state), store, coordinator, rules, alerts, space);
        SyncServiceImpl service = new SyncServiceImpl(registry, state, coordinator,
                new ShareJoiner(state, rules, alerts), store, writer, new TicketSigner(tmp.resolve("state"), clock), new PeerDirectory(clock));

        String name = "files-" + System.nanoTime();
        server = InProcessServerBuilder.forName(name).directExecutor()
                .addService(SyncServiceImpl.withAuthentication(service, registry)).build().start();
        channel = InProcessChannelBuilder.forName(name).directExecutor().build();
        stub = SyncServiceGrpc.newBlockingStub(channel);
        async = SyncServiceGrpc.newStub(channel);

        TEnrollResponse enrolled = stub.enroll(TEnrollRequest.newBuilder()
                .setEnrollmentToken(registry.createToken(Duration.ofHours(1)).token())
                .setRequestedName("pc").setProtocolVersion(ProtocolVersion.CURRENT).build());
        header = TRequestHeader.newBuilder().setDeviceId(enrolled.getDeviceId())
                .setDeviceSecret(enrolled.getDeviceSecret()).setProtocolVersion(ProtocolVersion.CURRENT).build();
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    private void createFolder(String name) {
        stub.createFolder(TCreateFolderRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID).setName(name).build());
    }

    private TMetadata manifest() {
        return stub.getManifest(TGetManifestRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID).build())
                .getManifest();
    }

    /** The device folder's manifest, without entry ids, plus each chunk's bytes by id. */
    private record Scan(TMetadata manifest, Map<String, byte[]> chunks) {
    }

    private Scan scan() throws IOException {
        TMetadata scanned = new ManifestBuilder(device).build();
        TMetadata.Builder b = scanned.toBuilder().clearFiles();
        Map<String, byte[]> chunks = new LinkedHashMap<>();
        for (TFileMetadata f : scanned.getFilesList()) {
            b.addFiles(f.toBuilder().setId(""));
            if (f.getEntryType() != EEntryType.E_ENTRY_TYPE_FILE) {
                continue;
            }
            long offset = 0;
            try (RandomAccessFile in = new RandomAccessFile(device.resolve(Coordinator.relativePath(f)).toFile(), "r")) {
                for (TFileChunkMetadata c : f.getChunksList()) {
                    byte[] bytes = new byte[(int) c.getLength()];
                    in.seek(offset);
                    in.readFully(bytes);
                    offset += c.getLength();
                    chunks.put(c.getId(), bytes);
                }
            }
        }
        return new Scan(b.build(), chunks);
    }

    private TUploadChunkResponse upload(String chunkId, byte[] raw) throws Exception {
        CompletableFuture<TUploadChunkResponse> done = new CompletableFuture<>();
        StreamObserver<TUploadChunkRequest> out = async.uploadChunk(new StreamObserver<>() {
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
            }
        });
        byte[] compressed = TransitCodec.compress(raw);
        int half = compressed.length / 2;
        out.onNext(TUploadChunkRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID).setChunkId(chunkId)
                .setData(ByteString.copyFrom(compressed, 0, half)).build());
        out.onNext(TUploadChunkRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID).setChunkId(chunkId)
                .setData(ByteString.copyFrom(compressed, half, compressed.length - half)).build());
        out.onCompleted();
        try {
            return done.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw (Exception) e.getCause();
        }
    }

    private TPushResponse push(long base, TMetadata manifest) {
        return stub.push(TPushRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID).setBaseVersion(base)
                .setManifest(manifest).build());
    }

    private static byte[] random(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    @Test
    void createFolderMakesTheShareAndAskingAgainIsSafe() {
        createFolder("Saves");
        createFolder("Saves");

        List<String> names = stub.listFolders(TListFoldersRequest.newBuilder().setHeader(header).build())
                .getFoldersList().stream().map(f -> f.getFolderId() + "=" + f.getName()).toList();
        assertEquals(List.of(FOLDER_ID + "=Saves"), names);
        assertTrue(Files.isDirectory(files.resolve("Saves")));
        assertEquals(0, manifest().getVersion());
    }

    @Test
    void refusedShareNameTellsTheDeviceWhy() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> createFolder(".hidden"));
        assertEquals(Status.Code.FAILED_PRECONDITION, e.getStatus().getCode());
        assertFalse(e.getStatus().getDescription().isBlank());
    }

    @Test
    void manifestOfAnUnknownShareIsNotFound() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, this::manifest);
        assertEquals(Status.Code.NOT_FOUND, e.getStatus().getCode());
    }

    @Test
    void anUnsupportedProtocolVersionIsRefusedOnEveryCall() {
        header = header.toBuilder().setProtocolVersion(999).build();
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> createFolder("Saves"));
        assertEquals(Status.Code.FAILED_PRECONDITION, e.getStatus().getCode());
    }

    @Test
    void queryListsOnlyTheChunksTheServerLacks() throws Exception {
        createFolder("Saves");
        Files.write(device.resolve("a.dat"), random(300_000, 1));
        Scan s = scan();
        List<String> ids = new ArrayList<>(s.chunks().keySet());
        upload(ids.getFirst(), s.chunks().get(ids.getFirst()));

        List<String> missing = stub.queryMissingChunks(TQueryMissingChunksRequest.newBuilder().setHeader(header)
                .setFolderId(FOLDER_ID).addAllChunkIds(ids).build()).getMissingChunkIdsList();

        assertEquals(ids.subList(1, ids.size()), missing);
    }

    @Test
    void uploadedChunkIsStoredOnlyWhenItMatchesItsId() throws Exception {
        createFolder("Saves");
        byte[] raw = random(20_000, 2);
        String id = ChunkStore.sha256Hex(raw);

        assertTrue(upload(id, raw).getStored());
        assertTrue(store.has(FOLDER_ID, id));

        String wrong = ChunkStore.sha256Hex(random(10, 3));
        Exception e = assertThrows(Exception.class, () -> upload(wrong, raw));
        assertEquals(Status.Code.INVALID_ARGUMENT, assertInstanceOf(StatusRuntimeException.class, e).getStatus().getCode());
        assertFalse(store.has(FOLDER_ID, wrong));
    }

    @Test
    void uploadToAFullDiskIsRefusedAsOutOfSpace() {
        createFolder("Saves");
        freeBytes.set(0);
        byte[] raw = random(20_000, 4);

        Exception e = assertThrows(Exception.class, () -> upload(ChunkStore.sha256Hex(raw), raw));
        assertEquals(Status.Code.RESOURCE_EXHAUSTED,
                assertInstanceOf(StatusRuntimeException.class, e).getStatus().getCode());
    }

    @Test
    void pushWithEveryChunkUploadedWritesTheFilesOnTheServer() throws Exception {
        createFolder("Saves");
        Files.createDirectories(device.resolve("slot1"));
        Files.write(device.resolve("slot1/save.dat"), random(500_000, 5));
        Files.writeString(device.resolve("notes.txt"), "hello");
        Scan s = scan();
        for (Map.Entry<String, byte[]> c : s.chunks().entrySet()) {
            upload(c.getKey(), c.getValue());
        }

        TPushResponse r = push(0, s.manifest());

        assertTrue(r.getAccepted());
        assertEquals(1, r.getNewVersion());
        assertFalse(r.getServerCopyIncomplete());
        assertArrayEquals(Files.readAllBytes(device.resolve("slot1/save.dat")),
                Files.readAllBytes(files.resolve("Saves/slot1/save.dat")));
        assertEquals("hello", Files.readString(files.resolve("Saves/notes.txt")));
        assertEquals(1, manifest().getVersion());
    }

    @Test
    void pushingTheSameFolderAgainDoesNotBumpTheVersion() throws Exception {
        createFolder("Saves");
        Files.writeString(device.resolve("notes.txt"), "hello");
        Scan s = scan();
        for (Map.Entry<String, byte[]> c : s.chunks().entrySet()) {
            upload(c.getKey(), c.getValue());
        }
        push(0, s.manifest());

        TPushResponse again = push(1, scan().manifest());

        assertTrue(again.getAccepted());
        assertEquals(1, again.getNewVersion());
    }

    @Test
    void pushWithoutTheChunksListsWhatIsMissing() throws Exception {
        createFolder("Saves");
        Files.write(device.resolve("a.dat"), random(100_000, 6));
        Scan s = scan();

        TPushResponse r = push(0, s.manifest());

        assertFalse(r.getAccepted());
        assertEquals(List.copyOf(s.chunks().keySet()), r.getMissingChunkIdsList());
        assertEquals(0, manifest().getVersion());
    }

    @Test
    void pushOnAnOldBaseGetsTheCurrentManifestBack() throws Exception {
        createFolder("Saves");
        Files.writeString(device.resolve("notes.txt"), "hello");
        Scan s = scan();
        for (Map.Entry<String, byte[]> c : s.chunks().entrySet()) {
            upload(c.getKey(), c.getValue());
        }
        push(0, s.manifest());
        Files.writeString(device.resolve("notes.txt"), "changed");
        Scan changed = scan();
        for (Map.Entry<String, byte[]> c : changed.chunks().entrySet()) {
            upload(c.getKey(), c.getValue());
        }

        TPushResponse r = push(0, changed.manifest());

        assertFalse(r.getAccepted());
        assertEquals(1, r.getCurrentManifest().getVersion());
        assertTrue(r.getMissingChunkIdsList().isEmpty());
    }

    @Test
    void pushToAnUnknownShareIsNotFound() throws Exception {
        Files.writeString(device.resolve("notes.txt"), "hello");
        TMetadata m = scan().manifest();
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> push(0, m));
        assertEquals(Status.Code.NOT_FOUND, e.getStatus().getCode());
    }

    /** The chunk as the server sends it back, decompressed, after joining every part. */
    private byte[] download(String chunkId) throws Exception {
        java.io.ByteArrayOutputStream data = new java.io.ByteArrayOutputStream();
        var parts = stub.downloadChunk(TDownloadChunkRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID)
                .setChunkId(chunkId).build());
        while (parts.hasNext()) {
            TDownloadChunkResponse part = parts.next();
            data.writeBytes(part.getData().toByteArray());
        }
        return TransitCodec.decompress(data.toByteArray(), 16 * 1024 * 1024);
    }

    private Scan pushAll() throws Exception {
        Scan s = scan();
        for (Map.Entry<String, byte[]> c : s.chunks().entrySet()) {
            upload(c.getKey(), c.getValue());
        }
        assertTrue(push(manifest().getVersion(), s.manifest()).getAccepted());
        return s;
    }

    @Test
    void downloadServesAChunkFromTheShareFilesOnceTheyAreWritten() throws Exception {
        createFolder("Saves");
        Files.write(device.resolve("a.dat"), random(400_000, 11));
        Scan s = pushAll();

        for (Map.Entry<String, byte[]> c : s.chunks().entrySet()) {
            assertFalse(store.has(FOLDER_ID, c.getKey()), "the store keeps no chunk once the file is written");
            assertArrayEquals(c.getValue(), download(c.getKey()));
        }
    }

    @Test
    void downloadServesAChunkStillWaitingInTheStore() throws Exception {
        createFolder("Saves");
        byte[] raw = random(30_000, 12);
        String id = ChunkStore.sha256Hex(raw);
        upload(id, raw);

        assertArrayEquals(raw, download(id));
    }

    @Test
    void downloadOfAChunkTheServerDoesNotHoldIsNotFound() throws Exception {
        createFolder("Saves");
        String id = ChunkStore.sha256Hex(random(10, 13));

        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> download(id));
        assertEquals(Status.Code.NOT_FOUND, e.getStatus().getCode());
    }

    @Test
    void downloadOfAChunkWhoseServerFileWasEditedIsNotFound() throws Exception {
        createFolder("Saves");
        Files.write(device.resolve("a.dat"), random(50_000, 14));
        Scan s = pushAll();
        Files.write(files.resolve("Saves/a.dat"), random(50_000, 15));

        String id = s.chunks().keySet().iterator().next();
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> download(id));
        assertEquals(Status.Code.NOT_FOUND, e.getStatus().getCode());
    }

    @Test
    void downloadFromAStoppedShareTellsTheDeviceToAskTheServerOwner() throws Exception {
        createFolder("Saves");
        Files.write(device.resolve("a.dat"), random(50_000, 17));
        Scan s = pushAll();
        Files.delete(files.resolve("Saves").resolve(FolderMarkerFile.FILE_NAME));

        String id = s.chunks().keySet().iterator().next();
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> download(id));
        assertEquals(Status.Code.FAILED_PRECONDITION, e.getStatus().getCode());
        assertEquals("the server stopped this share, ask the server owner", e.getStatus().getDescription());
    }

    @Test
    void downloadFromAnUnknownShareIsNotFound() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> download(ChunkStore.sha256Hex(random(10, 16))));
        assertEquals(Status.Code.NOT_FOUND, e.getStatus().getCode());
    }

    @Test
    void manifestTellsTheDeviceItsClockOffsetAndTheWarningLimit() {
        createFolder("Saves");
        header = header.toBuilder().setDeviceTimeMillis(clock.millis() + 420_000).build();

        TGetManifestResponse r = stub.getManifest(TGetManifestRequest.newBuilder().setHeader(header)
                .setFolderId(FOLDER_ID).build());

        assertEquals(420_000, r.getClockOffsetMillis());
        assertEquals(Duration.ofMinutes(5).toMillis(), r.getClockWarningMillis());
    }

    @Test
    void listTellsEachShareSizeAndTheClockOffset() throws Exception {
        createFolder("project/a");
        Files.write(device.resolve("a.dat"), random(1_000, 20));
        Files.write(device.resolve("b.dat"), random(2_000, 21));
        pushAll();
        header = header.toBuilder().setDeviceTimeMillis(clock.millis() - 90_000).build();

        var r = stub.listFolders(TListFoldersRequest.newBuilder().setHeader(header).build());

        assertEquals(1, r.getFoldersCount());
        assertEquals("project/a", r.getFolders(0).getName());
        assertEquals(3_000, r.getFolders(0).getSizeBytes());
        assertEquals(-90_000, r.getClockOffsetMillis());
        assertEquals(Duration.ofMinutes(5).toMillis(), r.getClockWarningMillis());
    }

    private static ErrorCode codeOf(Executable call) {
        return RemoteError.code(assertThrows(StatusRuntimeException.class, call)).orElseThrow();
    }

    @Test
    void aRefusedCallCarriesTheCodeOfItsReason() throws Exception {
        String missing = ChunkStore.sha256Hex(random(10, 20));
        assertEquals(ErrorCode.SHARE_NOT_FOUND, codeOf(this::manifest));
        assertEquals(ErrorCode.SHARE_NAME_DOT, codeOf(() -> createFolder(".hidden")));

        createFolder("Saves");
        assertEquals(ErrorCode.CHUNK_NOT_ON_SERVER, codeOf(() -> download(missing)));
        TMetadata otherChunker = scan().manifest().toBuilder().setChunkerVersion(99).build();
        assertEquals(ErrorCode.CHUNKER_VERSION, codeOf(() -> push(0, otherChunker)));
        coordinator.beginMove(FOLDER_ID);
        TMetadata manifest = scan().manifest();
        assertEquals(ErrorCode.SHARE_BEING_MOVED, codeOf(() -> push(0, manifest)));
        coordinator.endMove(FOLDER_ID);

        Files.delete(files.resolve("Saves").resolve(FolderMarkerFile.FILE_NAME));
        assertEquals(ErrorCode.SHARE_STOPPED, codeOf(() -> download(missing)));
        coordinator.retire(FOLDER_ID, 1);
        assertEquals(ErrorCode.SHARE_ENDED, codeOf(this::manifest));

        header = header.toBuilder().setProtocolVersion(999).build();
        assertEquals(ErrorCode.PROTOCOL_VERSION, codeOf(this::manifest));
    }

    @Test
    void aRefusedUploadCarriesTheCodeOfItsReason() {
        createFolder("Saves");
        byte[] raw = random(20_000, 21);

        assertEquals(ErrorCode.CHUNK_DAMAGED, codeOf(() -> upload(ChunkStore.sha256Hex(random(10, 22)), raw)));
        freeBytes.set(0);
        assertEquals(ErrorCode.SERVER_DISK_FULL, codeOf(() -> upload(ChunkStore.sha256Hex(raw), raw)));
    }
}
