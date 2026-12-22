package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareWriterTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path device;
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
        Path files = Files.createDirectories(tmp.resolve("files"));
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

    /** Scans the device folder, uploads every chunk the store lacks, and makes it the share's manifest. */
    private TMetadata publish() throws IOException {
        return publish(Set.of());
    }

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
        TMetadata current = state.manifest(FOLDER_ID);
        TMetadata next = scanned.toBuilder().setId(FOLDER_ID).setVersion(current.getVersion() + 1).build();
        state.putManifest(FOLDER_ID, next);
        return next;
    }

    private static byte[] random(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    private void assertSameFile(String relativePath) throws IOException {
        Path a = device.resolve(relativePath);
        Path b = share.resolve(relativePath);
        assertArrayEquals(Files.readAllBytes(a), Files.readAllBytes(b), relativePath);
        assertEquals(Files.getLastModifiedTime(a).toMillis(), Files.getLastModifiedTime(b).toMillis(), relativePath);
    }

    @Test
    void filesFoldersAndContentsMatchTheManifest() throws IOException {
        Files.createDirectories(device.resolve("slot1/empty"));
        Files.write(device.resolve("slot1/save.dat"), random(700_000, 1));
        Files.writeString(device.resolve("readme.txt"), "hi");
        publish();

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertSameFile("slot1/save.dat");
        assertSameFile("readme.txt");
        assertTrue(Files.isDirectory(share.resolve("slot1/empty")));
    }

    @Test
    void executableBitIsKept() throws IOException {
        Path script = device.resolve("run.sh");
        Files.writeString(script, "#!/bin/sh\n");
        Set<PosixFilePermission> perms = new HashSet<>(Files.getPosixFilePermissions(script));
        perms.add(PosixFilePermission.OWNER_EXECUTE);
        Files.setPosixFilePermissions(script, perms);
        publish();

        writer.materialize(FOLDER_ID);

        assertTrue(Files.getPosixFilePermissions(share.resolve("run.sh")).contains(PosixFilePermission.OWNER_EXECUTE));
    }

    @Test
    void symlinkInsideTheFolderIsRecreated() throws IOException {
        Files.writeString(device.resolve("target.txt"), "t");
        Files.createSymbolicLink(device.resolve("link"), Path.of("target.txt"));
        publish();

        writer.materialize(FOLDER_ID);

        assertTrue(Files.isSymbolicLink(share.resolve("link")));
        assertEquals(Path.of("target.txt"), Files.readSymbolicLink(share.resolve("link")));
    }

    @Test
    void markerFileIsNeverTouched() throws IOException {
        Files.writeString(device.resolve("a.txt"), "a");
        Files.writeString(device.resolve(FolderMarkerFile.FILE_NAME), "another-id");
        publish();

        writer.materialize(FOLDER_ID);

        assertEquals(FOLDER_ID, FolderMarkerFile.read(share).orElseThrow());
    }

    @Test
    void indexIsSavedAndUsedChunksAreRemoved() throws IOException {
        Files.write(device.resolve("save.dat"), random(300_000, 2));
        TMetadata m = publish();

        writer.materialize(FOLDER_ID);

        TMetadata saved = new ServerIndex(state).loadOrRebuild(FOLDER_ID);
        assertEquals(m.getFiles(0).getCheckSum(), saved.getFiles(0).getCheckSum());
        for (TFileChunkMetadata c : m.getFiles(0).getChunksList()) {
            assertFalse(store.has(FOLDER_ID, c.getId()));
        }
    }

    @Test
    void unchangedFileIsNotRewritten() throws IOException {
        Files.writeString(device.resolve("a.txt"), "same");
        publish();
        writer.materialize(FOLDER_ID);
        Object before = Files.readAttributes(share.resolve("a.txt"), BasicFileAttributes.class).fileKey();
        Files.writeString(device.resolve("b.txt"), "new");
        publish();

        writer.materialize(FOLDER_ID);

        assertEquals(before, Files.readAttributes(share.resolve("a.txt"), BasicFileAttributes.class).fileKey());
        assertSameFile("b.txt");
    }

    @Test
    void changedFileIsRebuiltFromUnchangedChunksAlreadyOnTheServer() throws IOException {
        byte[] data = random(1_200_000, 3);
        Files.write(device.resolve("save.dat"), data);
        publish();
        writer.materialize(FOLDER_ID);
        TMetadata oldIndex = index.loadOrRebuild(FOLDER_ID);
        Set<String> oldChunks = new HashSet<>();
        oldIndex.getFiles(0).getChunksList().forEach(c -> oldChunks.add(c.getId()));
        data[data.length - 10] ^= 0x55;
        Files.write(device.resolve("save.dat"), data);

        publish(oldChunks);
        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete(), "missing: " + r.missingChunkIds());
        assertSameFile("save.dat");
    }

    @Test
    void missingChunkLeavesThatFileOutListsTheChunkAndWritesTheRest() throws IOException {
        Files.writeString(device.resolve("ok.txt"), "fine");
        Files.writeString(device.resolve("lost.txt"), "never uploaded");
        TMetadata scanned = new ManifestBuilder(device).build();
        String lostChunk = scanned.getFilesList().stream()
                .filter(f -> f.getNameWithExtension().equals("lost.txt")).findFirst().orElseThrow()
                .getChunks(0).getId();
        publish(Set.of(lostChunk));

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertEquals(java.util.List.of(lostChunk), r.missingChunkIds());
        assertSameFile("ok.txt");
        assertTrue(Files.notExists(share.resolve("lost.txt")));
    }

    @Test
    void fullDiskPausesTheShareKeepsChunksAndRaisesAnAlert() throws IOException {
        Files.write(device.resolve("save.dat"), random(200_000, 4));
        TMetadata m = publish();
        freeBytes.set(10);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertTrue(r.diskFull());
        assertTrue(writer.isPaused(FOLDER_ID));
        assertTrue(Files.notExists(share.resolve("save.dat")));
        for (TFileChunkMetadata c : m.getFiles(0).getChunksList()) {
            assertTrue(store.has(FOLDER_ID, c.getId()));
        }
        assertTrue(alerts.list().getLast().message().contains("Saves"));
    }

    @Test
    void pausedShareResumesOnceThereIsSpace() throws IOException {
        Files.write(device.resolve("save.dat"), random(200_000, 5));
        publish();
        freeBytes.set(10);
        writer.materialize(FOLDER_ID);
        freeBytes.set(Long.MAX_VALUE);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertFalse(writer.isPaused(FOLDER_ID));
        assertSameFile("save.dat");
    }

    @Test
    void writingAFileNeedsRoomForItsStagedChunksAndTheAssembledCopy() throws IOException {
        Files.write(device.resolve("save.dat"), random(200_000, 6));
        publish();
        freeBytes.set(300_000);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.diskFull());
        assertTrue(Files.notExists(share.resolve("save.dat")));
    }

    @Test
    void incompleteWriteLeavesNoTemporaryFilesBehind() throws IOException {
        Files.write(device.resolve("a.bin"), random(200_000, 7));
        Files.write(device.resolve("b.bin"), random(200_000, 8));
        TMetadata scanned = new ManifestBuilder(device).build();
        String withheld = scanned.getFilesList().stream().filter(f -> f.getNameWithExtension().equals("b.bin"))
                .findFirst().orElseThrow().getChunks(0).getId();
        publish(Set.of(withheld));

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertSameFile("a.bin");
        Path assemble = rules.temporaryDirectory().resolve("assemble");
        try (var left = Files.walk(assemble)) {
            assertEquals(List.of(), left.filter(Files::isRegularFile).toList());
        } catch (java.nio.file.NoSuchFileException gone) {
            // nothing left at all
        }
    }

    @Test
    void shareBeingMovedIsNotWritten() throws IOException {
        Files.writeString(device.resolve("a.txt"), "a");
        publish();
        coordinator.beginMove(FOLDER_ID);

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertTrue(Files.notExists(share.resolve("a.txt")));
    }

    @Test
    void entryEscapingTheShareIsSkipped() throws IOException {
        TFileMetadata escape = TestManifests.dir("../outside");
        state.putManifest(FOLDER_ID, TestManifests.manifest(escape).toBuilder().setId(FOLDER_ID).setVersion(1).build());

        writer.materialize(FOLDER_ID);

        assertTrue(Files.notExists(share.getParent().resolve("outside")));
    }

    @Test
    void fileWhoseChunkListDoesNotMatchItsChecksumIsNotWritten() throws IOException {
        Files.writeString(device.resolve("a.txt"), "aaa");
        Files.writeString(device.resolve("b.txt"), "bbb");
        TMetadata m = publish();
        TMetadata.Builder tampered = m.toBuilder();
        for (int i = 0; i < tampered.getFilesCount(); i++) {
            if (tampered.getFiles(i).getNameWithExtension().equals("a.txt")) {
                TFileMetadata other = m.getFilesList().stream()
                        .filter(f -> f.getNameWithExtension().equals("b.txt")).findFirst().orElseThrow();
                tampered.setFiles(i, tampered.getFiles(i).toBuilder().clearChunks().addAllChunks(other.getChunksList()));
            }
        }
        state.putManifest(FOLDER_ID, tampered.build());

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertTrue(Files.notExists(share.resolve("a.txt")));
        assertSameFile("b.txt");
    }

    @Test
    void emptyFileIsWritten() throws IOException {
        Files.write(device.resolve("empty.bin"), new byte[0]);
        publish();

        assertTrue(writer.materialize(FOLDER_ID).complete());
        assertSameFile("empty.bin");
    }

    @Test
    void fileTimeIsSetEvenWhenOnlyTheTimeChanged() throws IOException {
        Path a = device.resolve("a.txt");
        Files.writeString(a, "same");
        publish();
        writer.materialize(FOLDER_ID);
        Files.setLastModifiedTime(a, FileTime.fromMillis(1_600_000_000_000L));
        publish();

        writer.materialize(FOLDER_ID);

        assertEquals(1_600_000_000_000L, Files.getLastModifiedTime(share.resolve("a.txt"), LinkOption.NOFOLLOW_LINKS).toMillis());
    }

    @Test
    void whatTheWriterWroteIsItsOwnWriteUntilSomeoneChangesIt() throws IOException {
        Files.createDirectories(device.resolve("slot1"));
        Files.writeString(device.resolve("slot1/save.dat"), "first");
        publish();
        writer.materialize(FOLDER_ID);

        assertTrue(writer.isOwnWrite(FOLDER_ID, "slot1"));
        assertTrue(writer.isOwnWrite(FOLDER_ID, "slot1/save.dat"));
        assertFalse(writer.isOwnWrite(FOLDER_ID, "other.dat"));

        Files.writeString(share.resolve("slot1/save.dat"), "edited by hand");

        assertFalse(writer.isOwnWrite(FOLDER_ID, "slot1/save.dat"));
    }

    @Test
    void aRemovalTheWriterMadeIsItsOwnWriteWhileThePathStaysAbsent() throws IOException {
        Files.writeString(device.resolve("old.dat"), "old");
        TMetadata first = publish();
        writer.materialize(FOLDER_ID);
        TFileMetadata old = first.getFilesList().get(0);
        TMetadata noted = first.toBuilder().setVersion(2).clearFiles()
                .addFiles(old.toBuilder().setDeleted(true)).build();
        state.putManifest(FOLDER_ID, noted);
        writer.materialize(FOLDER_ID);

        assertFalse(Files.exists(share.resolve("old.dat")));
        assertTrue(writer.isOwnWrite(FOLDER_ID, "old.dat"));

        Files.writeString(share.resolve("old.dat"), "back");

        assertFalse(writer.isOwnWrite(FOLDER_ID, "old.dat"));
    }

    @Test
    void forgettingOwnWritesMakesEveryPathForeign() throws IOException {
        Files.writeString(device.resolve("a.dat"), "a");
        publish();
        writer.materialize(FOLDER_ID);

        writer.forgetOwnWrites(FOLDER_ID);

        assertFalse(writer.isOwnWrite(FOLDER_ID, "a.dat"));
    }

    @Test
    void theManifestVersionFollowsTheStoredManifest() throws IOException {
        assertEquals(0, state.manifestVersion(FOLDER_ID));

        Files.writeString(device.resolve("a.txt"), "a");
        publish();

        assertEquals(1, state.manifestVersion(FOLDER_ID));
        assertEquals(1, new ServerState(tmp.resolve("state")).manifestVersion(FOLDER_ID));
    }
}
