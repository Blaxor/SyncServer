package ro.deiutzentertainment.nodefilesync.core.manifest;

import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Random;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsManifestChangeTest {

    @TempDir
    Path root;

    private static TFileMetadata entry(TMetadata m, String name) {
        return m.getFilesList().stream().filter(f -> f.getNameWithExtension().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aChangeIsCaughtOnceTheSizeOrTheModificationTimeDiffers() throws IOException {
        Path f = root.resolve("save.dat");
        Files.write(f, "AAAAAAAA".getBytes());
        FileTime fixed = FileTime.fromMillis(1_700_000_000_000L);
        Files.setLastModifiedTime(f, fixed);
        ManifestBuilder scanner = new ManifestBuilder(root);
        TFileMetadata first = entry(scanner.build(), "save.dat");

        Files.write(f, "BBBBBBBB".getBytes());
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_001_000L));
        TFileMetadata sameSizeOtherTime = entry(scanner.build(), "save.dat");

        Files.write(f, "CCCCCCCCC".getBytes());
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_001_000L));
        TFileMetadata otherSizeSameTime = entry(scanner.build(), "save.dat");

        assertNotEquals(first.getCheckSum(), sameSizeOtherTime.getCheckSum());
        assertNotEquals(sameSizeOtherTime.getCheckSum(), otherSizeSameTime.getCheckSum());
    }

    @Test
    void mtimeOnlyChangeKeepsChecksumAndChunkIds() throws IOException {
        Path f = root.resolve("save.dat");
        byte[] data = new byte[300_000];
        new Random(7).nextBytes(data);
        Files.write(f, data);
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_000_000L));
        TFileMetadata before = entry(new ManifestBuilder(root).build(), "save.dat");

        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_003_600_000L));
        TFileMetadata after = entry(new ManifestBuilder(root).build(), "save.dat");

        assertEquals(before.getCheckSum(), after.getCheckSum());
        assertEquals(before.getChunksList(), after.getChunksList());
        assertEquals(1_700_003_600_000L, after.getModifiedTimeMillis());
    }

    @Test
    void folderMtimeChangeDoesNotChangeAnyFileEntry() throws IOException {
        Files.createDirectories(root.resolve("sub"));
        Files.writeString(root.resolve("sub/a.txt"), "a");
        TMetadata before = new ManifestBuilder(root).build();

        Files.setLastModifiedTime(root.resolve("sub"), FileTime.fromMillis(1_500_000_000_000L));
        TMetadata after = new ManifestBuilder(root).build();

        assertEquals(before.getCheckSum(), after.getCheckSum());
        assertEquals(entry(before, "a.txt").getModifiedTimeMillis(), entry(after, "a.txt").getModifiedTimeMillis());
        assertEquals(before.getFilesCount(), after.getFilesCount());
    }

    @Test
    void manifestMtimeEqualsTheFilesystemMtimeInMillis() throws IOException {
        Path f = root.resolve("t.txt");
        Files.writeString(f, "x");
        long millis = 1_650_123_456_789L;
        Files.setLastModifiedTime(f, FileTime.fromMillis(millis));

        TFileMetadata e = entry(new ManifestBuilder(root).build(), "t.txt");

        assertEquals(millis, e.getModifiedTimeMillis());
        assertEquals(Files.getLastModifiedTime(f).toMillis(), e.getModifiedTimeMillis());
    }

    @Test
    void identicalContentInDifferentFilesGivesIdenticalChecksumAndChunks() throws IOException {
        byte[] data = new byte[400_000];
        new Random(3).nextBytes(data);
        Files.write(root.resolve("one.bin"), data);
        Files.createDirectories(root.resolve("sub"));
        Files.write(root.resolve("sub/two.bin"), data);
        Files.setLastModifiedTime(root.resolve("sub/two.bin"), FileTime.fromMillis(1_000_000_000_000L));

        TMetadata m = new ManifestBuilder(root).build();

        assertEquals(entry(m, "one.bin").getCheckSum(), entry(m, "two.bin").getCheckSum());
        assertEquals(entry(m, "one.bin").getChunksList(), entry(m, "two.bin").getChunksList());
    }

    @Test
    void emptyFileIsAnEntryWithZeroChunks() throws IOException {
        Files.createFile(root.resolve("empty.txt"));
        TFileMetadata e = entry(new ManifestBuilder(root).build(), "empty.txt");
        assertEquals(EEntryType.E_ENTRY_TYPE_FILE, e.getEntryType());
        assertEquals(0, e.getSize());
        assertEquals(0, e.getChunksCount());
        assertFalse(e.getCheckSum().isEmpty());
    }

    @Test
    void emptyFolderCreateDeleteAndRenameShowInTheEntryList() throws IOException {
        TMetadata none = new ManifestBuilder(root).build();
        Files.createDirectory(root.resolve("empty"));
        TMetadata created = new ManifestBuilder(root).build();
        Files.move(root.resolve("empty"), root.resolve("renamed"));
        TMetadata renamed = new ManifestBuilder(root).build();
        Files.delete(root.resolve("renamed"));
        TMetadata deleted = new ManifestBuilder(root).build();

        assertEquals(0, none.getFilesCount());
        assertEquals("empty", entry(created, "empty").getNameWithExtension());
        assertEquals(EEntryType.E_ENTRY_TYPE_DIRECTORY, entry(created, "empty").getEntryType());
        assertEquals(1, renamed.getFilesCount());
        assertEquals("renamed", renamed.getFiles(0).getNameWithExtension());
        assertEquals(0, deleted.getFilesCount());
    }

    @Test
    void fileGrowingDuringTheScanIsNeverRecordedWithMismatchedSizeAndChunks() throws Exception {
        Path f = root.resolve("growing.log");
        Files.write(f, new byte[2_000_000]);
        Files.writeString(root.resolve("stable.txt"), "stable");
        AtomicBoolean stop = new AtomicBoolean();
        Thread writer = new Thread(() -> {
            try (RandomAccessFile raf = new RandomAccessFile(f.toFile(), "rw")) {
                byte[] block = new byte[4096];
                while (!stop.get()) {
                    raf.seek(raf.length());
                    raf.write(block);
                }
            } catch (IOException ignored) {
                // writer is only a source of changes
            }
        });
        writer.start();
        ManifestBuilder builder = new ManifestBuilder(root);
        TMetadata manifest;
        try {
            manifest = builder.build();
        } finally {
            stop.set(true);
            writer.join();
        }

        for (TFileMetadata e : manifest.getFilesList()) {
            long chunked = e.getChunksList().stream().mapToLong(c -> c.getLength()).sum();
            assertEquals(e.getSize(), chunked, e.getNameWithExtension());
        }
        assertEquals("stable", new String(Files.readAllBytes(root.resolve("stable.txt"))));
        assertTrue(manifest.getFilesList().stream().anyMatch(e -> e.getNameWithExtension().equals("stable.txt")));

        TFileMetadata settled = entry(new ManifestBuilder(root).build(), "growing.log");
        assertEquals(Files.size(f), settled.getSize());
        assertNotEquals(ByteString.EMPTY, settled.getCheckSum());
    }
}
