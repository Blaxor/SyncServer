package ro.deiutzentertainment.nodefilesync.server.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.server.AlertLog;
import ro.deiutzentertainment.nodefilesync.server.ServerFolderPathRules;
import ro.deiutzentertainment.nodefilesync.server.ServerState;
import ro.deiutzentertainment.nodefilesync.server.ShareJoiner;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.admin;

/** Server start, restart, failed start and shutdown. */
class SyncthingLessonsServerRuntimeTest {

    @TempDir
    Path tmp;

    @AfterEach
    void resetLockWait() {
        AdminExecution.lockWait = StateLock.DEFAULT_WAIT;
    }

    private static InetSocketAddress anyPort() {
        return new InetSocketAddress("127.0.0.1", 0);
    }

    private Path dir(String name) throws Exception {
        return Files.createDirectories(tmp.resolve(name));
    }

    private static List<String> listing(Path dir) throws Exception {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void aSecondStartLeavesTheStateFolderUntouched() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        try (StateLock held = StateLock.acquire(state)) {
            List<String> before = listing(state);
            assertThrows(ServerRuntime.StartException.class,
                    () -> ServerRuntime.start(state, files, anyPort(), Duration.ofMillis(200)));
            assertEquals(before, listing(state));
            assertFalse(Files.exists(OneWriter.socketPath(state)));
        }
    }

    @Test
    void aFailedStartReleasesTheLockAndLeavesNoSocket() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        try (ServerSocket taken = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            InetSocketAddress busy = new InetSocketAddress("127.0.0.1", taken.getLocalPort());
            assertThrows(Exception.class, () -> ServerRuntime.start(state, files, busy, Duration.ofMillis(200)));
        }
        assertFalse(OneWriter.agentRunning(state));
        assertFalse(Files.exists(OneWriter.socketPath(state)));
        assertDoesNotThrow(() -> StateLock.acquire(state, Duration.ofMillis(200)).close());
        try (ServerRuntime again = ServerRuntime.start(state, files, anyPort(), Duration.ofSeconds(1))) {
            assertTrue(OneWriter.agentRunning(state));
        }
    }

    @Test
    @Disabled("Bug: an address that is already in use makes start fail with a raw I/O error instead of the clear start error that names the address")
    void anAddressAlreadyInUseIsReportedAsAStartError() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        try (ServerSocket taken = new ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
            InetSocketAddress busy = new InetSocketAddress("127.0.0.1", taken.getLocalPort());
            ServerRuntime.StartException e = assertThrows(ServerRuntime.StartException.class,
                    () -> ServerRuntime.start(state, files, busy, Duration.ofMillis(200)));
            assertTrue(e.getMessage().contains(String.valueOf(taken.getLocalPort())), e.getMessage());
        }
    }

    @Test
    void theServerStartsAgainOnTheSameStateAfterItWasStopped() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        for (int i = 0; i < 3; i++) {
            try (ServerRuntime runtime = ServerRuntime.start(state, files, anyPort(), Duration.ofSeconds(1))) {
                assertTrue(OneWriter.agentRunning(state));
                assertTrue(runtime.port() > 0);
            }
            assertFalse(OneWriter.agentRunning(state));
        }
    }

    @Test
    void stoppingTwiceIsHarmlessAndAdminCommandsThenRunDirectly() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        ServerRuntime runtime = ServerRuntime.start(state, files, anyPort(), Duration.ofSeconds(1));
        runtime.close();
        assertDoesNotThrow(runtime::close);
        AdminTestSupport.Result r = admin(state, files, "admin", "device", "list");
        assertEquals(0, r.exitCode(), r.stderr());
    }

    @Test
    void stoppingWhileAdminCommandsKeepArrivingFinishesPromptly() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        AdminExecution.lockWait = Duration.ofSeconds(2);
        ServerRuntime runtime = ServerRuntime.start(state, files, anyPort(), Duration.ofSeconds(1));
        AtomicBoolean stop = new AtomicBoolean();
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            List<Future<?>> callers = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                callers.add(pool.submit(() -> {
                    while (!stop.get()) {
                        admin(state, files, "admin", "token", "list");
                    }
                }));
            }
            Thread.sleep(300);
            assertTimeoutPreemptively(Duration.ofSeconds(30), runtime::close);
            Thread.sleep(200);
            stop.set(true);
            assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
                for (Future<?> c : callers) {
                    c.get();
                }
            });
        }
        assertFalse(OneWriter.agentRunning(state));
    }

    @Test
    void startingDoesNotWaitForTheIndexOfALargeShareWithADamagedIndex() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        ServerState serverState = new ServerState(state);
        String id = new ShareJoiner(serverState, new ServerFolderPathRules(files, state, Set.of()), new AlertLog())
                .join("Big", "pc").folderId();
        Path share = files.resolve("Big");
        for (int i = 0; i < 3000; i++) {
            Files.writeString(share.resolve("f" + i + ".txt"), "x" + i);
        }
        Files.createDirectories(serverState.indexFile(id).getParent());
        Files.write(serverState.indexFile(id), new byte[]{0x0A, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F});

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            try (ServerRuntime runtime = ServerRuntime.start(state, files, anyPort(), Duration.ofSeconds(1))) {
                assertTrue(OneWriter.agentRunning(state));
                assertEquals(0, admin(state, files, "admin", "folder", "location", "Big").exitCode());
            }
        });
    }

    @Test
    void anEmptySharesFileStartsAServerWithNoShares() throws Exception {
        Path state = dir("state");
        Path files = dir("files");
        Files.write(state.resolve("folders.pb"), new byte[0]);
        try (ServerRuntime runtime = ServerRuntime.start(state, files, anyPort(), Duration.ofSeconds(1))) {
            AdminTestSupport.Result r = admin(state, files, "admin", "device", "list");
            assertEquals(0, r.exitCode(), r.stderr());
            assertTrue(admin(state, files, "admin", "folder", "location", "Any").stderr().contains("no share named"));
        }
    }
}
