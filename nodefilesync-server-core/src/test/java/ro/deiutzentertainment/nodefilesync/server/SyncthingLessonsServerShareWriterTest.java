package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Writing a share's files on the server: free space, resuming, index cache and odd manifest entries. */
class SyncthingLessonsServerShareWriterTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path device;
    private Path files;
    private Path share;
    private ServerState state;
    private ServerFolderPathRules rules;
    private ChunkStore store;
    private Coordinator coordinator;
    private AlertLog alerts;
    private ServerIndex index;
    private AtomicLong freeBytes;
    private ShareWriter writer;

    @BeforeEach
    void setUp() throws IOException {
        device = Files.createDirectories(tmp.resolve("device"));
        files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        alerts = new AlertLog();
        new ShareJoiner(state, rules, alerts).join("Saves", "pc", FOLDER_ID);
        share = files.resolve("Saves");
        store = new ChunkStore(rules, FreeSpace.DISK);
        coordinator = new Coordinator(state);
        index = new ServerIndex(state);
        freeBytes = new AtomicLong(Long.MAX_VALUE);
        writer = new ShareWriter(state, index, store, coordinator, rules, alerts, path -> freeBytes.get());
    }

    private TMetadata publish() throws IOException {
        return publish(Set.of());
    }

    /** Scans the device folder, uploads every chunk not withheld, and makes the scan the share's manifest. */
    private TMetadata publish(Set<String> withhold) throws IOException {
        TMetadata scanned = new ManifestBuilder(device).build();
        for (TFileMetadata f : scanned.getFilesList()) {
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
                    if (!withhold.contains(c.getId())) {
                        store.put(FOLDER_ID, c.getId(), bytes);
                    }
                }
            }
        }
        TMetadata next = scanned.toBuilder().setId(FOLDER_ID)
                .setVersion(state.manifest(FOLDER_ID).getVersion() + 1).build();
        state.putManifest(FOLDER_ID, next);
        return next;
    }

    private static byte[] random(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    private Set<String> chunkIdsOf(String relativePath) throws IOException {
        Set<String> ids = new HashSet<>();
        for (TFileMetadata f : new ManifestBuilder(device).build().getFilesList()) {
            if (Coordinator.relativePath(f).equals(relativePath)) {
                f.getChunksList().forEach(c -> ids.add(c.getId()));
            }
        }
        return ids;
    }

    private long entriesIn(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> s = Files.list(dir)) {
            return s.count();
        }
    }

    @Test
    void fullDiskPausesTheShareWithoutAPartialFileAndKeepsTheUploadedChunks() throws IOException {
        Files.write(device.resolve("save.dat"), random(300_000, 1));
        publish();
        freeBytes.set(0);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.diskFull());
        assertFalse(r.complete());
        assertTrue(writer.isPaused(FOLDER_ID));
        assertFalse(Files.exists(share.resolve("save.dat")));
        for (String id : chunkIdsOf("save.dat")) {
            assertTrue(store.has(FOLDER_ID, id));
        }
        assertEquals(1, alerts.list().size());
    }

    @Test
    void pausedShareResumesOnTheNextWriteOnceSpaceReturnsWithoutARestart() throws IOException {
        Files.write(device.resolve("save.dat"), random(300_000, 2));
        publish();
        freeBytes.set(0);
        assertTrue(writer.materialize(FOLDER_ID).diskFull());

        freeBytes.set(Long.MAX_VALUE);
        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertFalse(r.diskFull());
        assertFalse(writer.isPaused(FOLDER_ID));
        assertArrayEquals(Files.readAllBytes(device.resolve("save.dat")), Files.readAllBytes(share.resolve("save.dat")));
    }

    @Test
    void metadataOnlyChangeNeedsNoFreeSpace() throws IOException {
        Path source = device.resolve("save.dat");
        Files.write(source, random(200_000, 3));
        Files.setLastModifiedTime(source, FileTime.fromMillis(1_700_000_000_000L));
        publish();
        assertTrue(writer.materialize(FOLDER_ID).complete());

        Files.setLastModifiedTime(source, FileTime.fromMillis(1_800_000_000_000L));
        publish();
        freeBytes.set(0);
        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertFalse(r.diskFull());
        assertEquals(1_800_000_000_000L, Files.getLastModifiedTime(share.resolve("save.dat")).toMillis());
    }

    @Test
    void shareThatIsAlreadyWrittenStaysUsableAndScannableOnAFullDisk() throws IOException {
        Files.write(device.resolve("save.dat"), random(100_000, 4));
        publish();
        assertTrue(writer.materialize(FOLDER_ID).complete());
        freeBytes.set(0);

        assertTrue(writer.materialize(FOLDER_ID).complete());
        TMetadata scanned = index.rescan(FOLDER_ID);

        assertEquals(1, scanned.getFilesCount());
        assertTrue(Files.isRegularFile(share.resolve("save.dat")));
    }

    @Test
    void freeSpaceIsCheckedBeforeEachFileNotOnlyAtTheStart() throws IOException {
        Files.write(device.resolve("a.bin"), random(50_000, 5));
        Files.write(device.resolve("b.bin"), random(50_000, 6));
        publish();
        AtomicInteger calls = new AtomicInteger();
        ShareWriter checking = new ShareWriter(state, index, store, coordinator, rules, alerts,
                path -> calls.incrementAndGet() <= 1 ? Long.MAX_VALUE : 0);

        ShareWriter.Result r = checking.materialize(FOLDER_ID);

        assertTrue(r.diskFull());
        assertTrue(Files.isRegularFile(share.resolve("a.bin")));
        assertFalse(Files.exists(share.resolve("b.bin")));
    }

    @Test
    void freeSpaceIsAskedOnlyAboutTheVolumeThatReceivesTheData() throws IOException {
        List<Path> asked = new CopyOnWriteArrayList<>();
        FreeSpace recording = path -> {
            asked.add(path.toAbsolutePath().normalize());
            return Long.MAX_VALUE;
        };
        ChunkStore recordingStore = new ChunkStore(rules, recording);
        ShareWriter recordingWriter = new ShareWriter(state, index, recordingStore, coordinator, rules, alerts, recording);
        Files.write(device.resolve("save.dat"), random(80_000, 7));
        TMetadata scanned = new ManifestBuilder(device).build();
        try (RandomAccessFile in = new RandomAccessFile(device.resolve("save.dat").toFile(), "r")) {
            for (TFileChunkMetadata c : scanned.getFiles(0).getChunksList()) {
                byte[] bytes = new byte[(int) c.getLength()];
                in.readFully(bytes);
                recordingStore.put(FOLDER_ID, c.getId(), bytes);
            }
        }
        state.putManifest(FOLDER_ID, scanned.toBuilder().setId(FOLDER_ID).setVersion(1).build());

        assertTrue(recordingWriter.materialize(FOLDER_ID).complete());

        assertFalse(asked.isEmpty());
        for (Path p : asked) {
            assertTrue(p.startsWith(files), p.toString());
            assertFalse(p.startsWith(state.root()), p.toString());
        }
    }

    @Test
    void realFreeSpaceFigureDoesNotRefuseASmallFile() throws IOException {
        ShareWriter real = new ShareWriter(state, index, new ChunkStore(rules, FreeSpace.DISK), coordinator, rules,
                alerts, FreeSpace.DISK);
        Files.writeString(device.resolve("note.txt"), "hello");
        publish();

        ShareWriter.Result r = real.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertFalse(r.diskFull());
        assertTrue(FreeSpace.DISK.usableBytes(share) > 0);
    }

    @Test
    void fullDiskLeavesNoScratchFilesAndNoChangeInTheShare() throws IOException {
        Files.write(device.resolve("save.dat"), random(250_000, 8));
        publish();
        freeBytes.set(0);

        assertTrue(writer.materialize(FOLDER_ID).diskFull());

        assertEquals(0, entriesIn(rules.temporaryDirectory().resolve("assemble").resolve(FOLDER_ID)));
        assertEquals(1, entriesIn(share));
    }

    @Test
    void writtenFileHasTheContentSizeAndStoredChunkHasTheRawSize() throws IOException {
        byte[] content = random(700_000, 9);
        Files.write(device.resolve("save.dat"), content);
        TMetadata m = publish();

        assertTrue(writer.materialize(FOLDER_ID).complete());

        assertEquals(content.length, Files.size(share.resolve("save.dat")));
        assertEquals(content.length, m.getFiles(0).getSize());
        byte[] chunk = random(12_345, 10);
        String id = ChunkStore.sha256Hex(chunk);
        assertTrue(store.put(FOLDER_ID, id, chunk));
        assertEquals(chunk.length, Files.size(rules.temporaryDirectory().resolve("chunks").resolve(FOLDER_ID).resolve(id)));
    }

    @Test
    void lostIndexCacheIsRebuiltWithoutRewritingFilesThatAreAlreadySynced() throws IOException {
        Files.write(device.resolve("save.dat"), random(200_000, 11));
        TMetadata m = publish();
        assertTrue(writer.materialize(FOLDER_ID).complete());
        Object keyBefore = Files.readAttributes(share.resolve("save.dat"), java.nio.file.attribute.BasicFileAttributes.class).fileKey();
        Files.delete(state.indexFile(FOLDER_ID));

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        Object keyAfter = Files.readAttributes(share.resolve("save.dat"), java.nio.file.attribute.BasicFileAttributes.class).fileKey();
        assertEquals(keyBefore, keyAfter);
        assertEquals(m.getVersion(), state.manifest(FOLDER_ID).getVersion());
    }

    @Test
    void rebuiltIndexListsExactlyTheFilesOnDiskWithoutTheMarker() throws IOException {
        Files.write(device.resolve("save.dat"), random(90_000, 12));
        Files.createDirectories(device.resolve("empty"));
        publish();
        assertTrue(writer.materialize(FOLDER_ID).complete());
        Files.delete(state.indexFile(FOLDER_ID));

        TMetadata rebuilt = index.loadOrRebuild(FOLDER_ID);

        List<String> paths = new ArrayList<>();
        rebuilt.getFilesList().forEach(f -> paths.add(Coordinator.relativePath(f)));
        assertEquals(Set.of("save.dat", "empty"), new HashSet<>(paths));
    }

    @Test
    @Disabled("Bug: the server index cache is trusted over the files, so a share whose files were removed or replaced"
            + " behind a leftover cache is never written again")
    void filesMissingBehindALeftoverIndexCacheAreWrittenAgain() throws IOException {
        Files.write(device.resolve("save.dat"), random(120_000, 13));
        publish();
        assertTrue(writer.materialize(FOLDER_ID).complete());
        Files.delete(share.resolve("save.dat"));
        publish();

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertTrue(Files.isRegularFile(share.resolve("save.dat")));
    }

    @Test
    void freshShareWithAnEmptyManifestIsWrittenWithoutError() throws IOException {
        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertEquals(1, entriesIn(share));
        assertEquals(0, index.loadOrRebuild(FOLDER_ID).getFilesCount());
    }

    @Test
    void zeroByteFilesAndEmptyFoldersAreWritten() throws IOException {
        Files.createFile(device.resolve("empty.txt"));
        Files.createDirectories(device.resolve("nothing/inside"));
        Files.write(device.resolve("full.txt"), random(1_000, 14));
        publish();

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertTrue(Files.isRegularFile(share.resolve("empty.txt")));
        assertEquals(0, Files.size(share.resolve("empty.txt")));
        assertTrue(Files.isDirectory(share.resolve("nothing/inside")));
        assertEquals(1_000, Files.size(share.resolve("full.txt")));
    }

    @Test
    void thousandsOfDirectoriesAreAllCreated() throws IOException {
        int created = 0;
        for (int a = 0; a < 20; a++) {
            for (int b = 0; b < 10; b++) {
                for (int c = 0; c < 15; c++) {
                    Files.createDirectories(device.resolve("d" + a).resolve("e" + b).resolve("f" + c));
                    created++;
                }
            }
        }
        publish();

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertTrue(Files.isDirectory(share.resolve("d19/e9/f14")));
        try (Stream<Path> walk = Files.walk(share)) {
            long leaves = walk.filter(p -> p.getFileName().toString().startsWith("f")).count();
            assertEquals(created, leaves);
        }
    }

    @Test
    void entryWhoseChunkListDoesNotMatchItsChecksumIsNotWritten() throws IOException {
        Files.write(device.resolve("save.dat"), random(600_000, 15));
        TMetadata m = publish();
        TFileMetadata file = m.getFiles(0);
        assertTrue(file.getChunksCount() > 1);
        TFileMetadata shortList = file.toBuilder().removeChunks(file.getChunksCount() - 1).build();
        state.putManifest(FOLDER_ID, m.toBuilder().clearFiles().addFiles(shortList).build());

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertFalse(Files.exists(share.resolve("save.dat")));
    }

    @Test
    void chunksNotUploadedAreTakenFromAnUnchangedFileAlreadyInTheShare() throws IOException {
        byte[] content = random(400_000, 16);
        Files.write(device.resolve("a.bin"), content);
        publish();
        assertTrue(writer.materialize(FOLDER_ID).complete());
        Set<String> ids = chunkIdsOf("a.bin");
        Files.write(device.resolve("b.bin"), content);
        publish(ids);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertArrayEquals(content, Files.readAllBytes(share.resolve("b.bin")));
    }

    @Test
    void chunkReadFromAFileThatChangedOnTheServerIsNotUsed() throws IOException {
        byte[] content = random(400_000, 17);
        Files.write(device.resolve("a.bin"), content);
        publish();
        assertTrue(writer.materialize(FOLDER_ID).complete());
        Set<String> ids = chunkIdsOf("a.bin");
        byte[] changed = content.clone();
        for (int i = 0; i < changed.length; i++) {
            changed[i] ^= 0x5A;
        }
        Files.write(share.resolve("a.bin"), changed);
        Files.write(device.resolve("b.bin"), content);
        publish(ids);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertFalse(r.missingChunkIds().isEmpty());
        assertFalse(Files.exists(share.resolve("b.bin")));
        assertNotNull(r.missingChunkIds());
    }

    @Test
    void missingShareFolderStopsTheShareInsteadOfBeingRecreated() throws IOException {
        Files.write(device.resolve("save.dat"), random(50_000, 18));
        publish();
        deleteTree(share);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertFalse(Files.exists(share));
    }

    @Test
    void missingMarkerStopsTheShareInsteadOfWritingFiles() throws IOException {
        Files.write(device.resolve("save.dat"), random(50_000, 19));
        publish();
        Files.delete(share.resolve(ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile.FILE_NAME));

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertFalse(Files.exists(share.resolve("save.dat")));
    }

    @Test
    void markerHoldingAnotherShareIdStopsTheShareWithOneAlert() throws IOException {
        Files.write(device.resolve("save.dat"), random(50_000, 20));
        publish();
        ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile.write(share, "some-other-share");

        ShareWriter.Result first = writer.materialize(FOLDER_ID);
        writer.materialize(FOLDER_ID);

        assertFalse(first.complete());
        assertFalse(Files.exists(share.resolve("save.dat")));
        assertEquals(1, alerts.list().size());
        assertTrue(alerts.list().getFirst().message().contains("does not belong to this share"));
    }

    @Test
    void chunkLookupsOnAGoneShareFolderWithNoCacheDoNotThrow() throws IOException {
        Files.write(device.resolve("save.dat"), random(50_000, 21));
        publish();
        Files.deleteIfExists(state.indexFile(FOLDER_ID));
        deleteTree(share);

        assertFalse(writer.filesHoldChunk(FOLDER_ID, "no-such-chunk"));
        assertTrue(writer.readChunk(FOLDER_ID, "no-such-chunk").isEmpty());
    }

    private static void deleteTree(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }
}
