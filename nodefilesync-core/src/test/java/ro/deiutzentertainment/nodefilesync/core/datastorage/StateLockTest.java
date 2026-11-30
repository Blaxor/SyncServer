package ro.deiutzentertainment.nodefilesync.core.datastorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * NFILESYNC-5: covers the v1 design's "One writer" rule (section 5) -- a second process (or
 * thread) cannot take the lock while it is held, a busy lock makes the caller wait up to 30
 * seconds and then fail without changing anything, and the lock is released when the holding
 * process dies.
 */
class StateLockTest {

    @Test
    void secondAcquireInTheSameJvmIsRefusedWhileTheFirstHoldsIt(@TempDir Path dir) throws Exception {
        try (StateLock first = StateLock.acquire(dir)) {
            assertThrows(LockTimeoutException.class, () -> StateLock.acquire(dir, Duration.ofMillis(200)),
                    "a second holder (even in the same JVM, via a different channel) must be refused");
        }
    }

    @Test
    void lockIsAvailableAgainAfterTheHolderCloses(@TempDir Path dir) throws Exception {
        try (StateLock first = StateLock.acquire(dir)) {
            // held
        }
        try (StateLock second = StateLock.acquire(dir, Duration.ofMillis(200))) {
            assertTrue(true, "re-acquiring after close must succeed promptly");
        }
    }

    @Test
    void aBusyLockIsRetriedAndEventuallyTimesOutWithoutChangingAnything(@TempDir Path dir) throws Exception {
        AtomicBoolean secondCallerRanItsMutation = new AtomicBoolean(false);
        try (StateLock first = StateLock.acquire(dir)) {
            long start = System.nanoTime();
            assertThrows(LockTimeoutException.class, () -> {
                try (StateLock second = StateLock.acquire(dir, Duration.ofMillis(300))) {
                    secondCallerRanItsMutation.set(true);
                }
            });
            long waitedMillis = Duration.ofNanos(System.nanoTime() - start).toMillis();
            assertTrue(waitedMillis >= 300, "must actually wait out the window before failing, waited " + waitedMillis + "ms");
        }
        assertFalse(secondCallerRanItsMutation.get(), "a refused caller must never run its mutation");
    }

    @Test
    void defaultWaitIsThirtySecondsPerTheDesignDoc() {
        // The full 30s wait is exercised above with a short timeout to keep the suite fast;
        // this pins the production constant itself so a change to it is a deliberate, visible edit.
        assertEquals(Duration.ofSeconds(30), StateLock.DEFAULT_WAIT);
    }

    @Test
    void twoThreadsInTheSameJvmContendCorrectly(@TempDir Path dir) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch firstHasLock = new CountDownLatch(1);
            CountDownLatch releaseFirst = new CountDownLatch(1);
            AtomicBoolean secondGotIn = new AtomicBoolean(false);

            var firstTask = pool.submit(() -> {
                try (StateLock lock = StateLock.acquire(dir)) {
                    firstHasLock.countDown();
                    releaseFirst.await();
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });

            assertTrue(firstHasLock.await(5, TimeUnit.SECONDS));

            var secondTask = pool.submit(() -> {
                try {
                    StateLock.acquire(dir, Duration.ofMillis(200));
                    secondGotIn.set(true);
                } catch (LockTimeoutException expected) {
                    // expected: first thread still holds it
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            });
            secondTask.get(5, TimeUnit.SECONDS);
            assertFalse(secondGotIn.get());

            releaseFirst.countDown();
            firstTask.get(5, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void lockIsReleasedWhenTheHoldingProcessDies(@TempDir Path dir) throws Exception {
        String classpath = System.getProperty("java.class.path");
        String javaBin = System.getProperty("java.home") + "/bin/java";
        Process holder = new ProcessBuilder(javaBin, "-cp", classpath,
                LockHolderMain.class.getName(), dir.toString())
                .redirectErrorStream(true)
                .start();
        try {
            // Wait for the subprocess to actually report it has the lock before probing.
            BufferedReader out = new BufferedReader(new InputStreamReader(holder.getInputStream(), StandardCharsets.UTF_8));
            String firstLine = readLineWithTimeout(out, Duration.ofSeconds(15));
            assertEquals("LOCKED", firstLine, "subprocess must report it holds the lock before we proceed");

            assertThrows(LockTimeoutException.class, () -> StateLock.acquire(dir, Duration.ofMillis(300)),
                    "the lock must still be held by the live subprocess");

            // Simulate the process dying (crash, kill -9): no cooperative shutdown, no finally
            // block in the child runs. The OS must release the flock on process exit regardless.
            holder.destroyForcibly();
            assertTrue(holder.waitFor(10, TimeUnit.SECONDS), "subprocess should die promptly");

            try (StateLock afterDeath = StateLock.acquire(dir, Duration.ofSeconds(10))) {
                assertTrue(true, "the lock must become available again once the holder process is gone");
            }
        } finally {
            holder.destroyForcibly();
        }
    }

    private static String readLineWithTimeout(BufferedReader reader, Duration timeout) throws Exception {
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            return pool.submit(reader::readLine).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } finally {
            pool.shutdownNow();
        }
    }
}
