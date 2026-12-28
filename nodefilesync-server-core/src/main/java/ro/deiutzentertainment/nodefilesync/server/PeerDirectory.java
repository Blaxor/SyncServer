package ro.deiutzentertainment.nodefilesync.server;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The devices that currently serve chunks to other devices, and where to reach them. It is kept in memory
 * only: devices announce themselves again every minute, so it fills up by itself after a restart.
 */
public final class PeerDirectory {

    /** How long an announcement counts; long enough to miss two of them. */
    public static final Duration ONLINE_FOR = Duration.ofMinutes(3);

    /** A device that serves chunks. */
    public record Peer(String deviceId, String address, int port) {
    }

    private record Announcement(Peer peer, Instant at) {
    }

    private final Map<String, Announcement> announcements = new ConcurrentHashMap<>();
    private final Clock clock;

    public PeerDirectory(Clock clock) {
        this.clock = clock;
    }

    /** Notes that the device serves chunks at this address from now on. */
    void announce(String deviceId, String address, int port) {
        announcements.put(deviceId, new Announcement(new Peer(deviceId, address, port), clock.instant()));
    }

    /** Notes that the device stopped serving chunks. */
    void withdraw(String deviceId) {
        announcements.remove(deviceId);
    }

    /** The devices whose last announcement still counts. */
    List<Peer> online() {
        Instant oldest = clock.instant().minus(ONLINE_FOR);
        announcements.values().removeIf(a -> !a.at().isAfter(oldest));
        return announcements.values().stream().map(Announcement::peer).toList();
    }
}
