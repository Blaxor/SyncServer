package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PeerDirectoryTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
    private final PeerDirectory directory = new PeerDirectory(clock);

    @Test
    void anAnnouncedDeviceIsOnlineAtItsAddress() {
        directory.announce("pc", "100.64.0.2", 7444);

        assertEquals(List.of(new PeerDirectory.Peer("pc", "100.64.0.2", 7444)), directory.online());
    }

    @Test
    void aDeviceThatStopsAnnouncingGoesOffline() {
        directory.announce("pc", "100.64.0.2", 7444);
        clock.advance(PeerDirectory.ONLINE_FOR);

        assertEquals(List.of(), directory.online());
    }

    @Test
    void aRepeatedAnnouncementKeepsTheDeviceOnline() {
        directory.announce("pc", "100.64.0.2", 7444);
        clock.advance(Duration.ofMinutes(2));
        directory.announce("pc", "100.64.0.2", 7444);
        clock.advance(Duration.ofMinutes(2));

        assertEquals(1, directory.online().size());
    }

    @Test
    void theLatestAddressReplacesTheEarlierOne() {
        directory.announce("pc", "100.64.0.2", 7444);
        directory.announce("pc", "100.64.0.9", 8000);

        assertEquals(List.of(new PeerDirectory.Peer("pc", "100.64.0.9", 8000)), directory.online());
    }

    @Test
    void aWithdrawnDeviceIsOffline() {
        directory.announce("pc", "100.64.0.2", 7444);
        directory.withdraw("pc");

        assertEquals(List.of(), directory.online());
    }
}
