package ro.deiutzentertainment.nodefilesync.core.control;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Control channel behaviour under failures, odd paths and concurrent callers. */
class SyncthingLessonsControlChannelTest {

    @TempDir
    Path dir;

    private static TControlResponse echo(List<String> args) {
        return TControlResponse.newBuilder().setStdout(String.join(",", args)).build();
    }

    @Test
    void aFailingHandlerGivesAnErrorReplyAndTheChannelKeepsAnswering() throws Exception {
        Path socket = dir.resolve("control.sock");
        try (ControlServer server = ControlServer.start(socket, args -> {
            if (args.contains("unknown")) {
                throw new IllegalArgumentException("no share with id unknown");
            }
            return echo(args);
        })) {
            TControlResponse failed = ControlClient.send(socket, List.of("folder", "unknown")).orElseThrow();
            assertEquals(1, failed.getExitCode());
            assertTrue(failed.getStderr().contains("no share with id unknown"), failed.getStderr());
            TControlResponse next = ControlClient.send(socket, List.of("ok")).orElseThrow();
            assertEquals(0, next.getExitCode());
            assertEquals("ok", next.getStdout());
        }
    }

    @Test
    void aSocketInAFolderWhoseNameLooksLikeAHostAndPortWorks() throws Exception {
        Path odd = Files.createDirectory(dir.resolve("host:8080#x"));
        Path socket = odd.resolve("control.sock");
        try (ControlServer server = ControlServer.start(socket, SyncthingLessonsControlChannelTest::echo)) {
            assertTrue(ControlClient.answers(socket));
            assertEquals("a", ControlClient.send(socket, List.of("a")).orElseThrow().getStdout());
        }
    }

    @Test
    void manyConcurrentCallersEachGetTheirOwnReply() throws Exception {
        Path socket = dir.resolve("control.sock");
        try (ControlServer server = ControlServer.start(socket, SyncthingLessonsControlChannelTest::echo);
             ExecutorService pool = Executors.newFixedThreadPool(16)) {
            assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
                List<Future<Optional<TControlResponse>>> replies = new ArrayList<>();
                for (int i = 0; i < 200; i++) {
                    int n = i;
                    replies.add(pool.submit(() -> ControlClient.send(socket, List.of("call", String.valueOf(n)))));
                }
                for (int i = 0; i < 200; i++) {
                    assertEquals("call," + i, replies.get(i).get().orElseThrow().getStdout());
                }
            });
        }
    }

    @Test
    void aConnectionThatSendsNothingDoesNotBlockOtherCallers() throws Exception {
        Path socket = dir.resolve("control.sock");
        try (ControlServer server = ControlServer.start(socket, SyncthingLessonsControlChannelTest::echo);
             SocketChannel idle = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            idle.connect(UnixDomainSocketAddress.of(socket));
            assertTimeoutPreemptively(Duration.ofSeconds(10), () ->
                    assertEquals("x", ControlClient.send(socket, List.of("x")).orElseThrow().getStdout()));
        }
    }

    @Test
    void afterTheServerIsClosedNobodyAnswersAndSendingReturnsEmpty() throws Exception {
        Path socket = dir.resolve("control.sock");
        ControlServer server = ControlServer.start(socket, SyncthingLessonsControlChannelTest::echo);
        server.close();
        assertFalse(ControlClient.answers(socket));
        assertTrue(ControlClient.send(socket, List.of("x")).isEmpty());
        server.close();
    }
}
