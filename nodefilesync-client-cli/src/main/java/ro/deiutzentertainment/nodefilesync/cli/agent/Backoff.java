package ro.deiutzentertainment.nodefilesync.cli.agent;

import java.time.Duration;

/** Waiting times that start at a first value, double each time and stop growing at a longest value. */
final class Backoff {

    private final Duration first;
    private final Duration longest;
    private Duration current;

    Backoff(Duration first, Duration longest) {
        Duration shortest = Duration.ofMillis(1);
        Duration start = first.compareTo(shortest) < 0 ? shortest : first;
        this.first = start.compareTo(longest) > 0 ? longest : start;
        this.longest = longest;
        this.current = this.first;
    }

    /** The time to wait now; the next call waits twice as long, up to the longest. */
    Duration next() {
        Duration wait = current;
        Duration doubled = current.multipliedBy(2);
        current = doubled.compareTo(longest) > 0 ? longest : doubled;
        return wait;
    }

    /** Starts again from the first value. */
    void reset() {
        current = first;
    }
}
