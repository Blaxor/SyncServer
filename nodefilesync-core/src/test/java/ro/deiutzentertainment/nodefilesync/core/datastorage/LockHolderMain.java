package ro.deiutzentertainment.nodefilesync.core.datastorage;

import java.nio.file.Path;
import java.time.Duration;

/**
 * Test helper run as a *separate* JVM process by {@link StateLockTest} to prove that
 * {@link StateLock} is held across processes, and that it is released when the holding process
 * dies (including a hard kill), without any cleanup code running in it.
 *
 * <p>Usage: {@code java ... LockHolderMain <stateDir>}. Prints {@code LOCKED} and flushes once the
 * lock is acquired, then blocks until the process is killed or stdin is closed.
 */
public final class LockHolderMain {

    private LockHolderMain() {
    }

    public static void main(String[] args) throws Exception {
        Path stateDir = Path.of(args[0]);
        try (StateLock ignored = StateLock.acquire(stateDir, Duration.ofSeconds(30))) {
            System.out.println("LOCKED");
            System.out.flush();
            // Block until killed, or until the parent test closes our stdin.
            System.in.read();
        }
    }
}
