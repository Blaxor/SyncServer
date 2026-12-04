package ro.deiutzentertainment.nodefilesync.core.manifest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsScanModeTest {

    @TempDir
    Path tmp;

    private static Map<String, String> modes(Path root) throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.sorted().toList()) {
                result.put(root.relativize(p).toString(), PosixFilePermissions.toString(Files.getPosixFilePermissions(p)));
            }
        }
        return result;
    }

    private static TFileMetadata entry(TMetadata m, String name) {
        return m.getFilesList().stream().filter(f -> f.getNameWithExtension().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void scanLeavesEveryModeUnchanged() throws IOException {
        Path root = Files.createDirectories(tmp.resolve("share"));
        Files.createDirectories(root.resolve("sub"));
        Files.writeString(root.resolve("plain.txt"), "p");
        Files.writeString(root.resolve("sub/run.sh"), "r");
        Files.setPosixFilePermissions(root.resolve("plain.txt"), PosixFilePermissions.fromString("rw-r-----"));
        Files.setPosixFilePermissions(root.resolve("sub/run.sh"), PosixFilePermissions.fromString("rwxr-x---"));
        Files.setPosixFilePermissions(root.resolve("sub"), PosixFilePermissions.fromString("rwxr-x---"));
        Map<String, String> before = modes(root);

        new ManifestBuilder(root).build();

        assertEquals(before, modes(root));
    }

    @Test
    void onlyTheOwnerExecuteBitIsRecorded() throws IOException {
        Path root = Files.createDirectories(tmp.resolve("share"));
        Files.writeString(root.resolve("exec.sh"), "x");
        Files.writeString(root.resolve("group-write.txt"), "g");
        Files.setPosixFilePermissions(root.resolve("exec.sh"), PosixFilePermissions.fromString("rwxr-xr-x"));
        Files.setPosixFilePermissions(root.resolve("group-write.txt"), PosixFilePermissions.fromString("rw-rw-rw-"));

        TMetadata m = new ManifestBuilder(root).build();

        assertTrue(entry(m, "exec.sh").getExecutable());
        assertFalse(entry(m, "group-write.txt").getExecutable());
    }

    @Test
    void modeChangeWithoutContentChangeKeepsChecksumsAndChunks() throws IOException {
        Path root = Files.createDirectories(tmp.resolve("share"));
        Path file = root.resolve("data.bin");
        Files.write(file, new byte[200_000]);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        TFileMetadata before = entry(new ManifestBuilder(root).build(), "data.bin");

        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-rw----"));
        TFileMetadata after = entry(new ManifestBuilder(root).build(), "data.bin");

        assertEquals(before.getCheckSum(), after.getCheckSum());
        assertEquals(before.getChunksList(), after.getChunksList());
        assertEquals(before.getExecutable(), after.getExecutable());
    }

    @Test
    void unreadableFolderIsRefusedAndTheRestOfTheScanCompletes() throws IOException {
        Path root = Files.createDirectories(tmp.resolve("share"));
        Path locked = Files.createDirectories(root.resolve("locked"));
        Files.writeString(locked.resolve("hidden.txt"), "h");
        Files.writeString(root.resolve("visible.txt"), "v");
        Files.setPosixFilePermissions(locked, Set.<PosixFilePermission>of());
        try {
            ManifestBuilder builder = new ManifestBuilder(root);
            TMetadata m = builder.build();

            assertTrue(m.getFilesList().stream().anyMatch(f -> f.getNameWithExtension().equals("visible.txt")));
            assertEquals(1, builder.refusedEntries().size());
            assertEquals("locked", builder.refusedEntries().get(0).relativePath());
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void userFilesNamedLikeTemporaryFilesAreScanned() throws IOException {
        Path root = Files.createDirectories(tmp.resolve("share"));
        for (String name : new String[]{"assemble-123.tmp", "chunk-abc.part", "notes.tmp", "incoming-1.part", "~draft"}) {
            Files.writeString(root.resolve(name), name);
        }

        TMetadata m = new ManifestBuilder(root).build();

        assertEquals(5, m.getFilesCount());
    }
}
