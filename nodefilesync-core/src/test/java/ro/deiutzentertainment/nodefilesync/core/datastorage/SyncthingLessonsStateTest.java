package ro.deiutzentertainment.nodefilesync.core.datastorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SyncthingLessonsStateTest {

    @TempDir
    Path tmp;

    @Test
    void secondScanRequestWhileTheLockIsHeldFailsImmediately() throws Exception {
        try (StateLock first = StateLock.acquire(tmp, Duration.ZERO)) {
            assertThrows(LockTimeoutException.class, () -> StateLock.acquire(tmp, Duration.ZERO));
        }
    }

    @Test
    void lockIsReleasedAfterAFailureInsideTheLockedWork() throws Exception {
        try (StateLock lock = StateLock.acquire(tmp, Duration.ZERO)) {
            throw new IllegalStateException("scan failed");
        } catch (IllegalStateException expected) {
            // work failed; the lock must still be free for the next run
        }
        assertDoesNotThrow(() -> StateLock.acquire(tmp, Duration.ZERO).close());
    }

    @Test
    void stateIsUsableFromAnExplicitRootWithoutAnyHomeDirectory() {
        ApplicationDataHelper helper = new ApplicationDataHelper(new StateDirectory(tmp.resolve("explicit-state")));
        assertEquals(0, helper.getTargets().getSerializedSize());
        assertEquals(0, helper.getLastSynced("none").getFilesCount());
    }
}
