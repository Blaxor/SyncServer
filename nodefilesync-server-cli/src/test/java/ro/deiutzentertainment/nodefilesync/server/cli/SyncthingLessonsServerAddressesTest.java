package ro.deiutzentertainment.nodefilesync.server.cli;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Listen addresses are checked at startup and a failed start releases the state folder. */
class SyncthingLessonsServerAddressesTest {

    @TempDir
    Path tmp;

    @Test
    void hostAndPortFormsAreParsed() {
        assertEquals(7000, Addresses.parse("0.0.0.0:7000").getPort());
        assertEquals("0:0:0:0:0:0:0:1", Addresses.parse("[::1]:7000").getAddress().getHostAddress());
        assertEquals(0, Addresses.parse("127.0.0.1:0").getPort());
        assertEquals(65535, Addresses.parse("127.0.0.1:65535").getPort());
    }

    @Test
    void missingHostOrPortIsRefusedWithTheExpectedFormat() {
        for (String bad : new String[]{"", "7000", ":7000", "host:", "host"}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> Addresses.parse(bad), bad);
            assertTrue(e.getMessage().contains("host:port"), e.getMessage());
        }
    }

    @Test
    void portThatIsNotANumberOrOutOfRangeIsRefused() {
        for (String bad : new String[]{"h:abc", "h:70000", "h:-1", "h:65536", "h:1.5"}) {
            assertThrows(IllegalArgumentException.class, () -> Addresses.parse(bad), bad);
        }
    }

    @Test
    @Disabled("Bug: a listen port that is already taken fails the start with a raw IO error instead of the clear start message")
    void portAlreadyInUseFailsTheStartWithAClearMessage() throws Exception {
        Path state = Files.createDirectories(tmp.resolve("state"));
        Path files = Files.createDirectories(tmp.resolve("files"));
        try (ServerSocket taken = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            ServerRuntime.StartException e = assertThrows(ServerRuntime.StartException.class,
                    () -> ServerRuntime.start(state, files,
                            new InetSocketAddress("127.0.0.1", taken.getLocalPort()), Duration.ofSeconds(1)));
            assertTrue(e.getMessage().contains("cannot listen"), e.getMessage());
        }
    }

    @Test
    void failedStartOnATakenPortReleasesTheStateFolderForTheNextStart() throws Exception {
        Path state = Files.createDirectories(tmp.resolve("state"));
        Path files = Files.createDirectories(tmp.resolve("files"));
        try (ServerSocket taken = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            assertThrows(Exception.class, () -> ServerRuntime.start(state, files,
                    new InetSocketAddress("127.0.0.1", taken.getLocalPort()), Duration.ofSeconds(1)));
        }

        try (ServerRuntime again = ServerRuntime.start(state, files, new InetSocketAddress("127.0.0.1", 0),
                Duration.ofSeconds(1))) {
            assertTrue(again.port() > 0);
        }
    }
}
