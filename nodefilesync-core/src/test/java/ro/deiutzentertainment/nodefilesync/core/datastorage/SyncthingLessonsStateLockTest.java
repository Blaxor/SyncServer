package ro.deiutzentertainment.nodefilesync.core.datastorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** State lock behaviour around stale lock files, missing folders, unusable folders and waiting. */
class SyncthingLessonsStateLockTest {

    @TempDir
    Path dir;

    @Test
    void aLeftOverLockFileOfADeadProcessDoesNotBlock() throws Exception {
        Files.writeString(dir.resolve(".lock"), "12345");
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            try (StateLock lock = StateLock.acquire(dir, Duration.ofMillis(300))) {
                assertTrue(Files.exists(dir.resolve(".lock")));
            }
        });
    }

    @Test
    void aSecondHolderFailsWithinTheWaitAndNamesTheStateFolder() throws Exception {
        try (StateLock first = StateLock.acquire(dir)) {
            long start = System.nanoTime();
            LockTimeoutException e = assertThrows(LockTimeoutException.class,
                    () -> StateLock.acquire(dir, Duration.ofMillis(200)));
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 5);
            assertTrue(e.getMessage().contains(dir.toString()), e.getMessage());
        }
    }

    @Test
    void aBusyLockIsTakenAsSoonAsTheHolderReleasesIt() throws Exception {
        StateLock first = StateLock.acquire(dir);
        CountDownLatch released = new CountDownLatch(1);
        Thread releaser = Thread.ofPlatform().start(() -> {
            try {
                Thread.sleep(300);
                first.close();
            } catch (Exception ignored) {
            } finally {
                released.countDown();
            }
        });
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            try (StateLock second = StateLock.acquire(dir, Duration.ofSeconds(5))) {
                assertTrue(released.getCount() == 0);
            }
        });
        releaser.join();
    }

    @Test
    void aMissingStateFolderIsCreatedBeforeLocking() throws Exception {
        Path nested = dir.resolve("a").resolve("b");
        try (StateLock lock = StateLock.acquire(nested, Duration.ofSeconds(1))) {
            assertTrue(Files.isDirectory(nested));
            assertTrue(Files.exists(nested.resolve(".lock")));
        }
    }

    @Test
    void aStateFolderPathThatIsAFileFailsNamingThePath() throws Exception {
        Path file = Files.writeString(dir.resolve("not-a-folder"), "x");
        IOException e = assertThrows(IOException.class, () -> StateLock.acquire(file, Duration.ofMillis(100)));
        assertTrue(e.getMessage().contains("not-a-folder"), e.getMessage());
    }

    @Test
    void aLockFileThatCannotBeCreatedFailsNamingThePath() throws Exception {
        Path locked = Files.createDirectory(dir.resolve("readonly"));
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(locked), "running with rights that ignore folder permissions");
            IOException e = assertThrows(IOException.class, () -> StateLock.acquire(locked, Duration.ofMillis(100)));
            assertTrue(e.getMessage().contains(locked.toString()), e.getMessage());
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void releasingTwiceDoesNotFail() throws Exception {
        StateLock lock = StateLock.acquire(dir);
        lock.close();
        assertDoesNotThrow(() -> StateLock.acquire(dir, Duration.ofMillis(200)).close());
    }
}
