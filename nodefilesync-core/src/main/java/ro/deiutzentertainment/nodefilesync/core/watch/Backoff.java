package ro.deiutzentertainment.nodefilesync.core.watch;

import java.time.Duration;

/** Waiting times that start at a first value, double each time and stop growing at a longest value. */
public final class Backoff {

    private final Duration first;
    private final Duration longest;
    private Duration current;

    public Backoff(Duration first, Duration longest) {
        Duration shortest = Duration.ofMillis(1);
        Duration start = first.compareTo(shortest) < 0 ? shortest : first;
        this.first = start.compareTo(longest) > 0 ? longest : start;
        this.longest = longest;
        this.current = this.first;
    }

    /** The time to wait now; the next call waits twice as long, up to the longest. */
    public Duration next() {
        Duration wait = current;
        Duration doubled = current.multipliedBy(2);
        current = doubled.compareTo(longest) > 0 ? longest : doubled;
        return wait;
    }

    /** Starts again from the first value. */
    public void reset() {
        current = first;
    }
}
