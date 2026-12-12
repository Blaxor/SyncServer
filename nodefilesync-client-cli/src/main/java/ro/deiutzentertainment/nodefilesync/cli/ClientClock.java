package ro.deiutzentertainment.nodefilesync.cli;

import java.time.Clock;
import java.time.Duration;

/**
 * The clock this device reports to the server. For tests of clock differences the environment
 * variable {@value #OFFSET_VARIABLE} (a whole number of seconds, negative for behind) makes it
 * run that far ahead of the real one; unset or not a number, it is the real clock.
 */
public final class ClientClock {

    /** Name of the test-mode environment variable that shifts this device's clock. */
    public static final String OFFSET_VARIABLE = "NODEFILESYNC_TEST_CLOCK_OFFSET_SECONDS";

    private ClientClock() {
    }

    /** The clock for this process, read from the environment. */
    public static Clock get() {
        return from(System.getenv(OFFSET_VARIABLE));
    }

    /** The system clock shifted by the given seconds; the system clock when the text is empty or not a number. */
    public static Clock from(String seconds) {
        if (seconds == null || seconds.isBlank()) {
            return Clock.systemUTC();
        }
        try {
            return Clock.offset(Clock.systemUTC(), Duration.ofSeconds(Long.parseLong(seconds.trim())));
        } catch (NumberFormatException e) {
            return Clock.systemUTC();
        }
    }
}
