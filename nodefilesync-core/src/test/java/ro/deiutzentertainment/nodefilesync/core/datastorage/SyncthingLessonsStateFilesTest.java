package ro.deiutzentertainment.nodefilesync.core.datastorage;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** State directory resolution and atomic file writes under unusual conditions. */
class SyncthingLessonsStateFilesTest {

    @TempDir
    Path dir;

    @Test
    @Disabled("Bug: an empty user home resolves the state directory to a relative path in the current directory instead of failing with a clear error")
    void anEmptyHomeIsNotResolvedToARelativePath() {
        assumeFalse(System.getenv("XDG_DATA_HOME") != null && !System.getenv("XDG_DATA_HOME").isBlank());
        assumeFalse(System.getProperty("os.name", "").toLowerCase().contains("win"));
        String previous = System.getProperty("user.home");
        System.setProperty("user.home", "");
        try {
            Path resolved;
            try {
                resolved = StateDirectory.resolveDefaultRoot();
            } catch (RuntimeException clearError) {
                assertTrue(clearError.getMessage() != null && !clearError.getMessage().isBlank());
                return;
            }
            assertTrue(resolved.isAbsolute(), "resolved to " + resolved);
        } finally {
            System.setProperty("user.home", previous);
        }
    }

    @Test
    void aStateFolderWithSpacesHashSignsAndUnicodeWorksEndToEnd() throws Exception {
        Path root = dir.resolve("my #state dir é");
        StateDirectory state = new StateDirectory(root);
        Path file = state.file("targets.pb");
        AtomicFiles.writeAtomic(file, new byte[]{1, 2, 3});
        try (StateLock lock = StateLock.acquire(root, Duration.ofSeconds(1))) {
            assertArrayEquals(new byte[]{1, 2, 3}, AtomicFiles.readOrEmpty(file));
        }
        assertTrue(Files.isDirectory(state.folderDir("folder#1")));
    }

    @Test
    void aFailedWriteLeavesTheOldContentAndNoTemporaryFile() throws Exception {
        Path target = dir.resolve("index.pb");
        AtomicFiles.writeAtomic(target, "old".getBytes(StandardCharsets.UTF_8));
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(dir), "running with rights that ignore folder permissions");
            assertThrows(IOException.class, () -> AtomicFiles.writeAtomic(target, "new".getBytes(StandardCharsets.UTF_8)));
            assertEquals("old", Files.readString(target));
        } finally {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------"));
        }
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(List.of("index.pb"), files.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void aStrayTemporaryFileDoesNotChangeWhatIsRead() throws Exception {
        Path target = dir.resolve("index.pb");
        AtomicFiles.writeAtomic(target, "good".getBytes(StandardCharsets.UTF_8));
        Files.write(dir.resolve("index.pb-123.tmp"), new byte[]{9, 9, 9, 9});
        assertEquals("good", new String(AtomicFiles.readOrEmpty(target), StandardCharsets.UTF_8));
        AtomicFiles.writeAtomic(target, "better".getBytes(StandardCharsets.UTF_8));
        assertEquals("better", Files.readString(target));
    }

    @Test
    void manyWritesLeaveOnlyTheTargetFile() throws Exception {
        Path target = dir.resolve("index.pb");
        for (int i = 0; i < 50; i++) {
            AtomicFiles.writeAtomic(target, new byte[]{(byte) i});
        }
        try (Stream<Path> files = Files.list(dir)) {
            assertEquals(List.of("index.pb"), files.map(p -> p.getFileName().toString()).toList());
        }
        assertEquals(Arrays.toString(new byte[]{49}), Arrays.toString(Files.readAllBytes(target)));
    }
}
