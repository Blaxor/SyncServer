package ro.deiutzentertainment.nodefilesync.core.device;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClockOffsetTest {

    @Test
    void describesAnOffsetInMinutesAndSecondsAheadOrBehind() {
        assertEquals("7m 5s ahead of the server", ClockOffset.describe(425_400));
        assertEquals("12s behind the server", ClockOffset.describe(-12_000));
        assertEquals("in step with the server", ClockOffset.describe(400));
    }

    @Test
    void onlyAnOffsetLargerThanTheLimitEitherWayIsAWarning() {
        long limit = 300_000;
        assertFalse(ClockOffset.isWrong(300_000, limit));
        assertTrue(ClockOffset.isWrong(300_001, limit));
        assertTrue(ClockOffset.isWrong(-300_001, limit));
    }
}
