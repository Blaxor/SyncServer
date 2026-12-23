package ro.deiutzentertainment.nodefilesync.core.control;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFolderException;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ControlChannelTest {

    @TempDir
    Path dir;

    private static TControlResponse echo(List<String> args) {
        return TControlResponse.newBuilder().setExitCode(args.size()).setStdout(String.join(",", args)).build();
    }

    @Test
    void aRequestReachesTheHandlerAndItsReplyComesBack() throws Exception {
        Path socket = dir.resolve("control.sock");
        try (ControlServer server = ControlServer.start(socket, ControlChannelTest::echo)) {
            Optional<TControlResponse> reply = ControlClient.send(socket, List.of("admin", "token", "list"));
            assertTrue(reply.isPresent());
            assertEquals(3, reply.get().getExitCode());
            assertEquals("admin,token,list", reply.get().getStdout());
        }
    }

    @Test
    void theSocketIsReadableAndWritableByItsOwnerOnly() throws Exception {
        Path socket = dir.resolve("control.sock");
        try (ControlServer server = ControlServer.start(socket, ControlChannelTest::echo)) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(socket)));
        }
    }

    @Test
    void nothingAnswersWhenThereIsNoSocket() throws Exception {
        Path socket = dir.resolve("control.sock");
        assertTrue(ControlClient.send(socket, List.of("x")).isEmpty());
        assertFalse(ControlClient.answers(socket));
    }

    @Test
    void aSocketFileLeftByAStoppedProcessDoesNotAnswer() throws Exception {
        Path socket = dir.resolve("control.sock");
        ServerSocketChannel dead = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        dead.bind(UnixDomainSocketAddress.of(socket));
        dead.close();
        assertTrue(Files.exists(socket));
        assertTrue(ControlClient.send(socket, List.of("x")).isEmpty());
    }

    @Test
    void startingReplacesALeftOverSocketFile() throws Exception {
        Path socket = dir.resolve("control.sock");
        Files.writeString(socket, "left over");
        try (ControlServer server = ControlServer.start(socket, ControlChannelTest::echo)) {
            assertTrue(ControlClient.answers(socket));
        }
    }

    @Test
    void closingRemovesTheSocket() throws Exception {
        Path socket = dir.resolve("control.sock");
        ControlServer.start(socket, ControlChannelTest::echo).close();
        assertFalse(Files.exists(socket));
        assertFalse(ControlClient.answers(socket));
    }

    @Test
    void aHandlerFailureIsReportedAsAFailedCommand() throws Exception {
        Path socket = dir.resolve("control.sock");
        try (ControlServer server = ControlServer.start(socket, args -> {
            throw new IllegalStateException("boom");
        })) {
            TControlResponse reply = ControlClient.send(socket, List.of("x")).orElseThrow();
            assertEquals(1, reply.getExitCode());
            assertTrue(reply.getStderr().contains("boom"), reply.getStderr());
        }
    }

    @Test
    void aSocketPathTooLongForTheSystemIsRefusedWithAClearMessage() {
        Path socket = dir.resolve("x".repeat(120)).resolve("control.sock");
        IOException e = assertThrows(IOException.class, () -> ControlServer.start(socket, ControlChannelTest::echo));
        assertTrue(e.getMessage().contains("too long"), e.getMessage());
    }

    @Test
    void closingWaitsForAReplyThatIsStillBeingMade() throws Exception {
        Path socket = dir.resolve("control.sock");
        java.util.concurrent.CountDownLatch inHandler = new java.util.concurrent.CountDownLatch(1);
        ControlServer server = ControlServer.start(socket, args -> {
            inHandler.countDown();
            Thread.sleep(300);
            return TControlResponse.newBuilder().setStdout("late").build();
        });
        java.util.concurrent.CompletableFuture<Optional<TControlResponse>> reply =
                java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return ControlClient.send(socket, List.of("slow"));
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
        assertTrue(inHandler.await(5, java.util.concurrent.TimeUnit.SECONDS));

        server.close();

        assertEquals("late", reply.get(5, java.util.concurrent.TimeUnit.SECONDS).orElseThrow().getStdout());
        assertFalse(Files.exists(socket));
    }

    @Test
    void aSocketPathTooLongForTheSystemHasItsOwnCode() {
        Path socket = dir.resolve("x".repeat(120)).resolve("control.sock");
        StateFolderException e = assertThrows(StateFolderException.class,
                () -> ControlServer.start(socket, ControlChannelTest::echo));
        assertEquals(ErrorCode.STATE_PATH_TOO_LONG, e.code());
    }
}
