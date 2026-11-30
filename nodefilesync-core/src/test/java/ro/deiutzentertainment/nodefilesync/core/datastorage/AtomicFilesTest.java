package ro.deiutzentertainment.nodefilesync.core.datastorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtomicFilesTest {

    @Test
    void readOrEmptyReturnsEmptyArrayForMissingFile(@TempDir Path dir) throws IOException {
        assertEquals(0, AtomicFiles.readOrEmpty(dir.resolve("missing.pb")).length);
    }

    @Test
    void writeThenReadRoundTrips(@TempDir Path dir) throws IOException {
        Path target = dir.resolve("state.pb");
        byte[] content = "hello state".getBytes(StandardCharsets.UTF_8);

        AtomicFiles.writeAtomic(target, content);

        assertArrayEquals(content, AtomicFiles.readOrEmpty(target));
    }

    @Test
    void overwriteReplacesContentCompletely(@TempDir Path dir) throws IOException {
        Path target = dir.resolve("state.pb");
        AtomicFiles.writeAtomic(target, "first version, much longer than the second one".getBytes(StandardCharsets.UTF_8));
        AtomicFiles.writeAtomic(target, "v2".getBytes(StandardCharsets.UTF_8));

        assertArrayEquals("v2".getBytes(StandardCharsets.UTF_8), AtomicFiles.readOrEmpty(target));
    }

    @Test
    void noTemporaryFileIsLeftBehindAfterASuccessfulWrite(@TempDir Path dir) throws IOException {
        Path target = dir.resolve("state.pb");
        AtomicFiles.writeAtomic(target, "content".getBytes(StandardCharsets.UTF_8));

        List<Path> entries;
        try (var stream = Files.list(dir)) {
            entries = stream.toList();
        }
        assertEquals(List.of(target), entries, "only the target file should remain, no leftover .tmp file");
    }

    @Test
    void anInterruptedWriteNeverCorruptsTheExistingFile(@TempDir Path dir) throws IOException {
        // Simulates a write that fails partway through (process killed, disk full, permission
        // change, ...): the target must still hold the last fully-written, valid content, never a
        // half-written mix of old and new. writeAtomic never writes into the target directly, only
        // into a temp file that is renamed on success, so a failure before the rename leaves the
        // target exactly as it was.
        Path target = dir.resolve("state.pb");
        byte[] original = "good version".getBytes(StandardCharsets.UTF_8);
        AtomicFiles.writeAtomic(target, original);

        Path readOnlyDir = dir.resolve("readonly");
        Files.createDirectory(readOnlyDir);
        Path lockedTarget = readOnlyDir.resolve("state.pb");
        AtomicFiles.writeAtomic(lockedTarget, original);
        assertTrue(readOnlyDir.toFile().setWritable(false), "test needs to be able to make the directory read-only");
        try {
            try {
                AtomicFiles.writeAtomic(lockedTarget, "new version that should never land".getBytes(StandardCharsets.UTF_8));
            } catch (IOException expected) {
                // Expected on most POSIX setups: temp-file creation in a read-only dir fails.
            }
            assertArrayEquals(original, AtomicFiles.readOrEmpty(lockedTarget),
                    "a write that fails before the atomic rename must leave the previous content intact");
        } finally {
            readOnlyDir.toFile().setWritable(true);
        }
    }
}
