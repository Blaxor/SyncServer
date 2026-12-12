package ro.deiutzentertainment.nodefilesync.cli;

import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientClockTest {

    private static long driftFromRealClock(Clock clock) {
        return clock.millis() - System.currentTimeMillis();
    }

    @Test
    void anUnsetOrEmptySettingIsTheRealClock() {
        assertTrue(Math.abs(driftFromRealClock(ClientClock.from(null))) < 2000);
        assertTrue(Math.abs(driftFromRealClock(ClientClock.from("  "))) < 2000);
    }

    @Test
    void aPositiveNumberOfSecondsRunsTheClockAhead() {
        long drift = driftFromRealClock(ClientClock.from("600"));

        assertTrue(Math.abs(drift - 600_000) < 2000, "drift " + drift);
    }

    @Test
    void aNegativeNumberOfSecondsRunsTheClockBehind() {
        long drift = driftFromRealClock(ClientClock.from("-90"));

        assertTrue(Math.abs(drift + 90_000) < 2000, "drift " + drift);
    }

    @Test
    void textThatIsNotANumberLeavesTheRealClock() {
        assertTrue(Math.abs(driftFromRealClock(ClientClock.from("soon"))) < 2000);
    }
}
