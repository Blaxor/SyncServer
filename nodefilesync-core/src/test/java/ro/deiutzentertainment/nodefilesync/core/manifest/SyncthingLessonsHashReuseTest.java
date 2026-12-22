package ro.deiutzentertainment.nodefilesync.core.manifest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsHashReuseTest {

    @TempDir
    Path root;

    private static TFileMetadata entry(TMetadata m, String name) {
        return m.getFilesList().stream().filter(f -> f.getNameWithExtension().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aRescanOfAFileWithUnchangedSizeAndTimeReusesItsEarlierHashWithoutReadingIt() throws IOException {
        Path f = root.resolve("big.dat");
        Files.write(f, "content".getBytes());
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_000_000L));
        ManifestBuilder scanner = new ManifestBuilder(root);
        TFileMetadata first = entry(scanner.build(), "big.dat");
        Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("---------"));

        TMetadata second = scanner.build();

        Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("rw-------"));
        assertEquals(first.getCheckSum(), entry(second, "big.dat").getCheckSum());
        assertTrue(scanner.refusedEntries().isEmpty(), scanner.refusedEntries().toString());
    }

    @Test
    void aChangedModificationTimeAndSizeGivesTheNewContentsHash() throws IOException {
        Path f = root.resolve("a.dat");
        Files.write(f, "one".getBytes());
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_000_000L));
        TFileMetadata before = entry(new ManifestBuilder(root).build(), "a.dat");

        Files.write(f, "one and more".getBytes());
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_100_000L));
        TFileMetadata after = entry(new ManifestBuilder(root).build(), "a.dat");

        assertNotEquals(before.getCheckSum(), after.getCheckSum());
    }

    @Test
    void theMemoryForgetsFilesThatAreNoLongerInTheFolder() throws IOException {
        Files.write(root.resolve("keep.dat"), "keep".getBytes());
        Files.write(root.resolve("gone.dat"), "gone".getBytes());
        Files.write(root.resolve("renamed.dat"), "renamed".getBytes());
        HashMemory memory = new HashMemory();
        new ManifestBuilder(root, ChunkerVersion.current(), Set.of(), p -> false, memory).build();
        assertEquals(3, memory.size());

        Files.delete(root.resolve("gone.dat"));
        Files.move(root.resolve("renamed.dat"), root.resolve("new-name.dat"));
        new ManifestBuilder(root, ChunkerVersion.current(), Set.of(), p -> false, memory).build();

        assertEquals(2, memory.size());
    }

    @Test
    void scanningOneFolderKeepsWhatTheMemoryHoldsForAnotherFolder(@TempDir Path other) throws IOException {
        Files.write(root.resolve("a.dat"), "a".getBytes());
        Files.write(other.resolve("b.dat"), "b".getBytes());
        HashMemory memory = new HashMemory();
        new ManifestBuilder(root, ChunkerVersion.current(), Set.of(), p -> false, memory).build();
        new ManifestBuilder(other, ChunkerVersion.current(), Set.of(), p -> false, memory).build();

        new ManifestBuilder(root, ChunkerVersion.current(), Set.of(), p -> false, memory).build();

        assertEquals(2, memory.size());
    }

    @Test
    void aReusedEntryGetsANewIdAndNoticesAChangedExecutableFlag() throws IOException {
        Path f = root.resolve("run.sh");
        Files.write(f, "echo".getBytes());
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_000_000L));
        HashMemory memory = new HashMemory();
        TFileMetadata first = entry(new ManifestBuilder(root, ChunkerVersion.current(), Set.of(), p -> false, memory).build(), "run.sh");
        Files.setPosixFilePermissions(f, PosixFilePermissions.fromString("rwx------"));
        Files.setLastModifiedTime(f, FileTime.fromMillis(1_700_000_000_000L));

        TFileMetadata second = entry(new ManifestBuilder(root, ChunkerVersion.current(), Set.of(), p -> false, memory).build(), "run.sh");

        assertEquals(first.getCheckSum(), second.getCheckSum());
        assertNotEquals(first.getId(), second.getId());
        assertTrue(second.getExecutable());
    }
}
