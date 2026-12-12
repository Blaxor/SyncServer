package ro.deiutzentertainment.nodefilesync.core.manifest;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;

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
    @Disabled("Bug: every scan reads and hashes every file again; a file whose size and modification time did not change is not matched to its earlier hash")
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
}
