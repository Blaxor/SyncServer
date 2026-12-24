package ro.deiutzentertainment.nodefilesync.core.datastorage;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;

/**
 * The exclusive lock on a device's state folder, per the v1 design (section 5, "One writer"):
 * one process owns a device's state at a time. With no agent running, a command takes this lock
 * for the duration of its own read-modify-write, works directly, and releases it; a busy lock
 * makes the next command wait up to 30 seconds and then fail, changing nothing.
 *
 * <p>Backed by {@link FileChannel#tryLock()} on a {@code .lock} file inside the state folder:
 * this is an OS-level advisory lock (POSIX {@code flock}/Windows locking), so it is held across
 * processes, not just within one JVM, and the OS releases it automatically if the holding
 * process dies or exits -- including a hard kill -- without needing any cleanup code to run.
 *
 * <p>A second attempt to lock the same file from a different {@link FileChannel} in the *same*
 * JVM throws {@link OverlappingFileLockException} instead of returning {@code null} from
 * {@code tryLock()}; this is treated the same as the lock being busy, so contention behaves the
 * same way for same-process and cross-process callers.
 */
@Slf4j
public final class StateLock implements AutoCloseable {

    public static final Duration DEFAULT_WAIT = Duration.ofSeconds(30);
    private static final Duration POLL_INTERVAL = Duration.ofMillis(50);

    private final FileChannel channel;
    private final FileLock lock;

    private StateLock(FileChannel channel, FileLock lock) {
        this.channel = channel;
        this.lock = lock;
    }

    public static StateLock acquire(Path stateRoot) throws IOException, LockTimeoutException {
        return acquire(stateRoot, DEFAULT_WAIT);
    }

    public static StateLock acquire(Path stateRoot, Duration maxWait) throws IOException, LockTimeoutException {
        FileChannel channel = openLockFile(stateRoot);
        long deadlineNanos = System.nanoTime() + maxWait.toNanos();
        try {
            while (true) {
                FileLock lock = tryLockOnce(channel);
                if (lock != null) {
                    return new StateLock(channel, lock);
                }
                if (System.nanoTime() >= deadlineNanos) {
                    throw new LockTimeoutException(
                            "State folder is locked by another process: " + stateRoot
                                    + " (waited " + maxWait.getSeconds() + "s)");
                }
                sleep(channel, POLL_INTERVAL);
            }
        } catch (IOException | LockTimeoutException | RuntimeException e) {
            channel.close();
            throw e;
        }
    }

    private static FileChannel openLockFile(Path stateRoot) throws StateFolderException {
        try {
            Files.createDirectories(stateRoot);
            return FileChannel.open(stateRoot.resolve(".lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.READ);
        } catch (IOException e) {
            throw new StateFolderException(stateRoot, e);
        }
    }

    private static FileLock tryLockOnce(FileChannel channel) throws IOException {
        try {
            return channel.tryLock();
        } catch (OverlappingFileLockException e) {
            // Already held by this JVM (a different channel on the same lock file); treat it
            // exactly like an external process holding it: busy, retry until the deadline.
            return null;
        }
    }

    private static void sleep(FileChannel channel, Duration duration) throws IOException {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for the state lock", ie);
        }
    }

    @Override
    public void close() throws IOException {
        try {
            lock.release();
        } finally {
            channel.close();
        }
    }
}
