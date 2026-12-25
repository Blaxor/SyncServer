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
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.transfer.TransitCodec;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TListFoldersRequest;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TPushRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPushResponse;
import ro.deiutzentertainment.nodefilesync.proto.TQueryMissingChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkResponse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sync service and push coordination under bad input, dropped uploads and large batches. */
class SyncthingLessonsServerProtocolTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String UNKNOWN_ID = "1b4e28ba-2fa1-41d2-883f-0016d3cca427";

    @TempDir
    Path tmp;

    private Path device;
    private Path files;
    private ServerState state;
    private ChunkStore store;
    private ShareWriter writer;
    private ServerIndex index;
    private Server server;
    private ManagedChannel channel;
    private SyncServiceGrpc.SyncServiceBlockingStub stub;
    private SyncServiceGrpc.SyncServiceStub async;
    private TRequestHeader header;
    private Coordinator coordinator;

    @BeforeEach
    void setUp() throws Exception {
        device = Files.createDirectories(tmp.resolve("device"));
        files = Files.createDirectories(tmp.resolve("files"));
        DeviceRegistry registry = new DeviceRegistry(tmp.resolve("registry"),
                new MutableClock(Instant.parse("2026-12-01T10:00:00Z")));
        state = new ServerState(tmp.resolve("state"));
        ServerFolderPathRules rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        AlertLog alerts = new AlertLog();
        store = new ChunkStore(rules, FreeSpace.DISK);
        coordinator = new Coordinator(state);
        index = new ServerIndex(state);
        writer = new ShareWriter(state, index, store, coordinator, rules, alerts, FreeSpace.DISK);
        SyncServiceImpl service = new SyncServiceImpl(registry, state, coordinator,
                new ShareJoiner(state, rules, alerts), store, writer,
                new TicketSigner(tmp.resolve("state"), Clock.systemUTC()), new PeerDirectory(Clock.systemUTC()));

        String name = "lessons-" + System.nanoTime();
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
        stub.createFolder(TCreateFolderRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID)
                .setName("Saves").build());
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    private static byte[] random(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    private TUploadChunkRequest part(String folderId, String chunkId, byte[] compressed) {
        return TUploadChunkRequest.newBuilder().setHeader(header).setFolderId(folderId).setChunkId(chunkId)
                .setData(ByteString.copyFrom(compressed)).build();
    }

    /** Sends the parts as one upload; with {@code abort} the client drops the stream after the parts. */
    private TUploadChunkResponse upload(List<TUploadChunkRequest> parts, boolean abort) throws Exception {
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
        parts.forEach(out::onNext);
        if (abort) {
            out.onError(Status.CANCELLED.withDescription("client went away").asRuntimeException());
            return null;
        }
        out.onCompleted();
        try {
            return done.get(10, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw (Exception) e.getCause();
        }
    }

    private static Status.Code codeOf(Throwable t) {
        return assertInstanceOf(StatusRuntimeException.class, t).getStatus().getCode();
    }

    @Test
    void everyCallForAnUnregisteredShareIsNotFoundAndTheServerKeepsAnswering() {
        StatusRuntimeException manifest = assertThrows(StatusRuntimeException.class, () -> stub.getManifest(
                TGetManifestRequest.newBuilder().setHeader(header).setFolderId(UNKNOWN_ID).build()));
        StatusRuntimeException query = assertThrows(StatusRuntimeException.class, () -> stub.queryMissingChunks(
                TQueryMissingChunksRequest.newBuilder().setHeader(header).setFolderId(UNKNOWN_ID)
                        .addChunkIds(ChunkStore.sha256Hex(new byte[]{1})).build()));
        StatusRuntimeException push = assertThrows(StatusRuntimeException.class, () -> stub.push(
                TPushRequest.newBuilder().setHeader(header).setFolderId(UNKNOWN_ID).setBaseVersion(0)
                        .setManifest(TestManifests.manifest()).build()));
        byte[] raw = random(1_000, 1);
        Exception upload = assertThrows(Exception.class,
                () -> upload(List.of(part(UNKNOWN_ID, ChunkStore.sha256Hex(raw), TransitCodec.compress(raw))), false));

        assertEquals(Status.Code.NOT_FOUND, manifest.getStatus().getCode());
        assertEquals(Status.Code.NOT_FOUND, query.getStatus().getCode());
        assertEquals(Status.Code.NOT_FOUND, push.getStatus().getCode());
        assertEquals(Status.Code.NOT_FOUND, codeOf(upload));
        assertEquals(1, stub.listFolders(TListFoldersRequest.newBuilder().setHeader(header).build()).getFoldersCount());
    }

    @Test
    void unsupportedProtocolVersionsAreRefusedClearlyEveryTime() {
        for (int version : new int[]{0, ProtocolVersion.CURRENT + 1, -1, 999}) {
            TRequestHeader odd = header.toBuilder().setProtocolVersion(version).build();
            for (int attempt = 0; attempt < 3; attempt++) {
                StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                        () -> stub.listFolders(TListFoldersRequest.newBuilder().setHeader(odd).build()));
                assertEquals(Status.Code.FAILED_PRECONDITION, e.getStatus().getCode());
                String text = e.getStatus().getDescription();
                assertTrue(text.contains(String.valueOf(version)) && text.contains("not supported"), text);
            }
        }
        assertEquals(1, stub.listFolders(TListFoldersRequest.newBuilder().setHeader(header).build()).getFoldersCount());
    }

    @Test
    void uploadWithAMalformedChunkIdIsRejectedAndStoresNothing() {
        byte[] raw = random(2_000, 2);
        for (String badId : List.of("zz", "", ChunkStore.sha256Hex(raw).toUpperCase(), "../" + ChunkStore.sha256Hex(raw))) {
            Exception e = assertThrows(Exception.class,
                    () -> upload(List.of(part(FOLDER_ID, badId, TransitCodec.compress(raw))), false), badId);
            assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(e), badId);
        }
        assertFalse(store.has(FOLDER_ID, ChunkStore.sha256Hex(raw)));
    }

    @Test
    void uploadThatSwitchesToAnotherChunkMidStreamIsRejected() {
        byte[] a = random(2_000, 3);
        byte[] b = random(2_000, 4);

        Exception e = assertThrows(Exception.class, () -> upload(List.of(
                part(FOLDER_ID, ChunkStore.sha256Hex(a), TransitCodec.compress(a)),
                part(FOLDER_ID, ChunkStore.sha256Hex(b), TransitCodec.compress(b))), false));

        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(e));
        assertFalse(store.has(FOLDER_ID, ChunkStore.sha256Hex(a)));
        assertFalse(store.has(FOLDER_ID, ChunkStore.sha256Hex(b)));
    }

    @Test
    void uploadOfBytesThatAreNotACompressedFrameIsRejected() {
        byte[] raw = random(2_000, 5);

        Exception e = assertThrows(Exception.class,
                () -> upload(List.of(part(FOLDER_ID, ChunkStore.sha256Hex(raw), raw)), false));

        assertEquals(Status.Code.INVALID_ARGUMENT, codeOf(e));
        assertFalse(store.has(FOLDER_ID, ChunkStore.sha256Hex(raw)));
    }

    @Test
    void droppedUploadStoresNothingAndTheNextUploadWorks() throws Exception {
        byte[] dropped = random(30_000, 6);
        byte[] next = random(30_000, 7);
        byte[] compressed = TransitCodec.compress(dropped);
        byte[] firstHalf = java.util.Arrays.copyOf(compressed, compressed.length / 2);

        upload(List.of(part(FOLDER_ID, ChunkStore.sha256Hex(dropped), firstHalf)), true);
        TUploadChunkResponse r = upload(
                List.of(part(FOLDER_ID, ChunkStore.sha256Hex(next), TransitCodec.compress(next))), false);

        assertTrue(r.getStored());
        assertFalse(store.has(FOLDER_ID, ChunkStore.sha256Hex(dropped)));
        assertTrue(store.has(FOLDER_ID, ChunkStore.sha256Hex(next)));
    }

    @Test
    void uploadAfterADroppedOneForTheSameChunkStoresTheCompleteChunk() throws Exception {
        byte[] raw = random(30_000, 8);
        byte[] compressed = TransitCodec.compress(raw);
        String id = ChunkStore.sha256Hex(raw);

        upload(List.of(part(FOLDER_ID, id, java.util.Arrays.copyOf(compressed, 10))), true);
        assertTrue(upload(List.of(part(FOLDER_ID, id, compressed)), false).getStored());

        assertEquals(Set.of(id), Set.of(store.get(FOLDER_ID, id).map(ChunkStore::sha256Hex).orElseThrow()));
    }

    @Test
    void pushWithPathsLeavingTheShareWritesNothingOutsideIt() throws Exception {
        Files.write(device.resolve("save.dat"), random(40_000, 9));
        TMetadata scanned = new ManifestBuilder(device).build();
        TFileMetadata real = scanned.getFiles(0);
        byte[] raw = Files.readAllBytes(device.resolve("save.dat"));
        long offset = 0;
        for (var c : real.getChunksList()) {
            byte[] bytes = java.util.Arrays.copyOfRange(raw, (int) offset, (int) (offset + c.getLength()));
            offset += c.getLength();
            store.put(FOLDER_ID, c.getId(), bytes);
        }
        TFileMetadata escaping = real.toBuilder().setFolderPath("../../escaped").setNameWithExtension("out.dat").build();
        TMetadata manifest = scanned.toBuilder().clearFiles().addFiles(escaping).addFiles(real).build();

        TPushResponse r = stub.push(TPushRequest.newBuilder().setHeader(header).setFolderId(FOLDER_ID)
                .setBaseVersion(0).setManifest(manifest).build());

        assertTrue(r.getAccepted());
        assertEquals(1, r.getRefusedCount());
        assertFalse(Files.exists(tmp.resolve("escaped")));
        assertFalse(Files.exists(files.getParent().resolve("escaped")));
        assertTrue(Files.isRegularFile(files.resolve("Saves/save.dat")));
    }

    @Test
    void everyEntryOfABatchIsEitherAppliedOrReported() {
        TMetadata proposed = TestManifests.manifest(
                TestManifests.file("ok1.txt", "a".repeat(64)),
                TestManifests.file("CON", "b".repeat(64)),
                TestManifests.file("dir/ok2.txt", "c".repeat(64)),
                TestManifests.file("bad:name.txt", "d".repeat(64)),
                TestManifests.file("trailing.", "e".repeat(64)),
                TestManifests.dir("dir"));

        PushResult r = coordinator.push(FOLDER_ID, "pc", 0, proposed, id -> true);

        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        assertEquals(3, state.manifest(FOLDER_ID).getFilesCount());
        assertEquals(3, r.refusedEntries().size());
        assertEquals(proposed.getFilesCount(), state.manifest(FOLDER_ID).getFilesCount() + r.refusedEntries().size());
    }

    @Test
    void manySmallFilesAreAcceptedInOnePushWithOneVersionBump() {
        List<TFileMetadata> entries = new ArrayList<>();
        for (int i = 0; i < 3_000; i++) {
            entries.add(TestManifests.file("batch/f" + i + ".txt", ChunkStore.sha256Hex(("c" + i).getBytes())));
        }
        TMetadata proposed = TestManifests.manifest(entries.toArray(TFileMetadata[]::new));

        PushResult r = coordinator.push(FOLDER_ID, "pc", 0, proposed, id -> true);

        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        assertEquals(1, r.newVersion());
        assertEquals(3_000, state.manifest(FOLDER_ID).getFilesCount());
        assertTrue(r.refusedEntries().isEmpty());
    }

    @Test
    void manifestFromAnotherChunkerVersionIsRejectedAndTheStoredOneIsUntouched() {
        TMetadata other = TestManifests.manifest(TestManifests.file("a.txt", "a".repeat(64))).toBuilder()
                .setChunkerVersion(ChunkerVersion.current().id() + 7).build();

        PushResult r = coordinator.push(FOLDER_ID, "pc", 0, other, id -> true);

        assertEquals(PushResult.Outcome.WRONG_CHUNKER_VERSION, r.outcome());
        assertEquals(0, state.manifest(FOLDER_ID).getVersion());
        assertEquals(0, state.manifest(FOLDER_ID).getFilesCount());
    }

    @Test
    void unreadableIndexCacheIsRebuiltInsteadOfBreakingTheShare() throws IOException {
        Files.writeString(files.resolve("Saves/existing.txt"), "hi");
        Files.createDirectories(state.indexFile(FOLDER_ID).getParent());
        Files.write(state.indexFile(FOLDER_ID), new byte[]{(byte) 0xFF, (byte) 0xFF, 0x13, 0x37, 0x00, 0x01});

        TMetadata rebuilt = index.loadOrRebuild(FOLDER_ID);

        assertEquals(1, rebuilt.getFilesCount());
        assertEquals("existing.txt", Coordinator.relativePath(rebuilt.getFiles(0)));
    }

    @Test
    void indexCacheFromAnotherChunkerVersionDoesNotStopWriting() throws IOException {
        Files.write(device.resolve("save.dat"), random(60_000, 10));
        TMetadata scanned = new ManifestBuilder(device).build();
        long offset = 0;
        byte[] raw = Files.readAllBytes(device.resolve("save.dat"));
        for (var c : scanned.getFiles(0).getChunksList()) {
            store.put(FOLDER_ID, c.getId(), java.util.Arrays.copyOfRange(raw, (int) offset, (int) (offset + c.getLength())));
            offset += c.getLength();
        }
        state.putManifest(FOLDER_ID, scanned.toBuilder().setId(FOLDER_ID).setVersion(1).build());
        index.save(FOLDER_ID, TMetadata.newBuilder().setId(FOLDER_ID).setChunkerVersion(ChunkerVersion.current().id() + 9)
                .addFiles(TestManifests.file("other.txt", "f".repeat(64))).build());

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertEquals(60_000, Files.size(files.resolve("Saves/save.dat")));
    }

    @Test
    void shareRegisteredAfterStartupIsServedWithoutARestart() {
        state.putFolder(TServerFolder.newBuilder().setFolderId(UNKNOWN_ID).setName("Later")
                .setPath(files.resolve("Later").toString()).build());

        TMetadata m = stub.getManifest(TGetManifestRequest.newBuilder().setHeader(header).setFolderId(UNKNOWN_ID).build())
                .getManifest();

        assertEquals(0, m.getVersion());
    }
}
