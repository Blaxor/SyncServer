package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.Backoff;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The waits between retries: first the send delay, then twice as long each time, up to a longest wait. */
class BackoffTest {

    @Test
    void theFirstWaitIsTheStartValueAndEachNextOneDoubles() {
        Backoff backoff = new Backoff(Duration.ofSeconds(5), Duration.ofHours(1));

        assertEquals(Duration.ofSeconds(5), backoff.next());
        assertEquals(Duration.ofSeconds(10), backoff.next());
        assertEquals(Duration.ofSeconds(20), backoff.next());
    }

    @Test
    void waitsStopGrowingAtTheLongestWait() {
        Backoff backoff = new Backoff(Duration.ofMinutes(20), Duration.ofHours(1));

        assertEquals(Duration.ofMinutes(20), backoff.next());
        assertEquals(Duration.ofMinutes(40), backoff.next());
        assertEquals(Duration.ofHours(1), backoff.next());
        assertEquals(Duration.ofHours(1), backoff.next());
    }

    @Test
    void resetStartsAgainFromTheFirstWait() {
        Backoff backoff = new Backoff(Duration.ofSeconds(5), Duration.ofHours(1));
        backoff.next();
        backoff.next();

        backoff.reset();

        assertEquals(Duration.ofSeconds(5), backoff.next());
    }

    @Test
    void aStartValueAboveTheLongestWaitUsesTheLongest() {
        Backoff backoff = new Backoff(Duration.ofHours(2), Duration.ofHours(1));

        assertEquals(Duration.ofHours(1), backoff.next());
    }

    @Test
    void aZeroStartValueStillGrows() {
        Backoff backoff = new Backoff(Duration.ZERO, Duration.ofSeconds(10));

        Duration first = backoff.next();
        Duration second = backoff.next();

        assertEquals(Duration.ofMillis(1), first);
        assertEquals(Duration.ofMillis(2), second);
    }
}
