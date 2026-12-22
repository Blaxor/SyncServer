package ro.deiutzentertainment.nodefilesync.cli;

import io.grpc.ManagedChannel;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.agent.ActivityLog;
import ro.deiutzentertainment.nodefilesync.cli.agent.AgentControl;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.cli.agent.RunningAgent;
import ro.deiutzentertainment.nodefilesync.cli.agent.SyncAgent;
import ro.deiutzentertainment.nodefilesync.cli.folder.CliTestSupport;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.core.control.ControlClient;
import ro.deiutzentertainment.nodefilesync.core.control.ControlServer;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Commands typed in another process reach the running agent, which is the only one working on the state. */
class AgentControlTest {

    @TempDir
    Path tmp;

    private FolderRegistry registry;
    private Path state;
    private ManagedChannel channel;
    private SyncAgent agent;
    private ControlServer control;
    private StateLock lock;

    @BeforeEach
    void setUp() {
        registry = CliTestSupport.registry(tmp);
        state = ClientStateRoot.get();
        ClientExecution.setLockWaitForTesting(Duration.ofMillis(300));
    }

    @AfterEach
    void tearDown() throws Exception {
        ClientExecution.setLockWaitForTesting(null);
        if (agent != null) {
            agent.close();
        }
        if (control != null) {
            control.close();
        }
        if (lock != null) {
            lock.close();
        }
        if (channel != null) {
            channel.shutdownNow();
        }
        RunningAgent.clear();
        ThreadOutput.uninstall();
        FolderRegistryLocator.setOverrideForTesting(null);
        ClientStateRoot.setForTesting(null);
    }

    private void startAgent() throws Exception {
        startAgent("127.0.0.1:1");
    }

    private void startAgent(String address) throws Exception {
        Files.createDirectories(state);
        lock = StateLock.acquire(state);
        channel = NettyChannelBuilder.forTarget(address).usePlaintext().build();
        TDeviceCredentials credentials = TDeviceCredentials.newBuilder().setServerAddress(address)
                .setDeviceId("d").setDeviceSecret("s").build();
        PrintStream quiet = new PrintStream(new ByteArrayOutputStream(), true);
        AgentSettings settings = new AgentSettings(Duration.ofMinutes(1), Duration.ofHours(1), Duration.ofMinutes(5),
                Duration.ofSeconds(60), Duration.ofMillis(100));
        agent = new SyncAgent(registry, state, channel, credentials, settings, quiet, quiet);
        agent.start();
        control = AgentControl.start(state, agent);
    }

    private Path folderPath(String name) throws Exception {
        return Files.createDirectories(tmp.resolve(name));
    }

    private static void await(BooleanSupplier condition, String what) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("not true within 20 seconds: " + what);
            }
            Thread.sleep(25);
        }
    }

    @Test
    void d5_150_aCommandStillAnswersWhileASyncIsStuckOnAServerThatNeverReplies() throws Exception {
        try (java.net.ServerSocket silent = new java.net.ServerSocket(0, 10, java.net.InetAddress.getLoopbackAddress())) {
            Thread acceptor = new Thread(() -> {
                try {
                    while (true) {
                        silent.accept();
                    }
                } catch (java.io.IOException closed) {
                    // the socket was closed at the end of the test
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();
            startAgent("127.0.0.1:" + silent.getLocalPort());
            Path saves = folderPath("saves");
            registry.add(new FolderRecord("id-1", "saves", saves, List.of(), true,
                    FolderRecord.DEFAULT_SEND_DELAY));
            agent.refresh();
            await(() -> agent.status().stream().anyMatch(s -> "syncing".equals(s.state())), "the sync is stuck");

            long start = System.nanoTime();
            CliTestSupport.Result r = CliTestSupport.run("folder", "list");

            assertEquals(0, r.exitCode(), r.stderr());
            assertTrue(r.stdout().contains("saves"));
            assertTrue(System.nanoTime() - start < 5_000_000_000L);
        }
    }

    @Test
    void d5_127_aChangeGoesToTheRunningAgentWhileItHoldsTheState() throws Exception {
        startAgent();
        Path saves = folderPath("saves");

        CliTestSupport.Result r = CliTestSupport.run("folder", "add", saves.toString(), "--name", "saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(registry.findAll().stream().anyMatch(f -> f.name().equals("saves")));
    }

    @Test
    void d5_128_aReadingCommandAnswersFromTheRunningAgent() throws Exception {
        startAgent();
        registry.add(new FolderRecord("id-1", "saves", folderPath("saves"), List.of(), false,
                FolderRecord.DEFAULT_SEND_DELAY));

        CliTestSupport.Result r = CliTestSupport.run("folder", "list");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("saves"), r.stdout());
    }

    @Test
    void d5_129_aLockHeldWithNoAnswerFailsTheCommandAndChangesNothing() throws Exception {
        Files.createDirectories(state);
        lock = StateLock.acquire(state);
        Path saves = folderPath("saves");

        CliTestSupport.Result r = CliTestSupport.run("folder", "add", saves.toString(), "--name", "saves");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("nothing was changed"), r.stderr());
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void d5_130_withNoAgentACommandRunsDirectlyAndReleasesTheLock() throws Exception {
        Path saves = folderPath("saves");

        CliTestSupport.Result r = CliTestSupport.run("folder", "add", saves.toString(), "--name", "saves");

        assertEquals(0, r.exitCode(), r.stderr());
        StateLock free = StateLock.acquire(state, Duration.ofMillis(200));
        free.close();
    }

    @Test
    void d5_131_aRelativePathIsRelativeToTheFolderTheCommandWasTypedIn() throws Exception {
        startAgent();
        Path typedIn = folderPath("typed-in");
        Files.createDirectories(typedIn.resolve("saves"));

        TControlResponse reply = ControlClient.send(OneWriter.socketPath(state),
                List.of(AgentControl.CWD_PREFIX + typedIn, "folder", "add", "saves", "--name", "saves")).orElseThrow();

        assertEquals(0, reply.getExitCode(), reply.getStderr());
        assertEquals(typedIn.resolve("saves"), registry.findAll().get(0).localPath());
    }

    @Test
    void d5_132_stopAsksTheAgentToStopAndWaitsUntilItHas() throws Exception {
        startAgent();
        Thread closer = Thread.ofVirtual().start(() -> {
            try {
                agent.awaitStop();
                control.close();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });

        CliTestSupport.Result r = CliTestSupport.run("stop");

        closer.join();
        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("stopped"), r.stdout());
        assertFalse(OneWriter.agentRunning(state));
    }

    @Test
    void d5_133_stopWithNoAgentSaysNotRunning() {
        CliTestSupport.Result r = CliTestSupport.run("stop");

        assertEquals(0, r.exitCode());
        assertTrue(r.stdout().contains("not running"), r.stdout());
    }

    @Test
    void d5_134_statusThroughTheAgentSaysItRunsAndShowsEachFolder() throws Exception {
        startAgent();
        registry.add(new FolderRecord("id-1", "saves", folderPath("saves"), List.of(), true,
                FolderRecord.DEFAULT_SEND_DELAY));
        registry.add(new FolderRecord("id-2", "old", folderPath("old"), List.of(), false,
                FolderRecord.DEFAULT_SEND_DELAY));
        agent.refresh();
        await(() -> agent.status().size() == 1, "the agent watches the enabled folder");

        CliTestSupport.Result r = CliTestSupport.run("status");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("agent: running (process "), r.stdout());
        assertTrue(r.stdout().contains("folder: saves: "), r.stdout());
        assertTrue(r.stdout().contains("folder: old: paused"), r.stdout());
    }

    @Test
    void d5_135_statusShowsWhyAFolderCannotSync() throws Exception {
        startAgent();
        registry.add(new FolderRecord("id-1", "saves", folderPath("saves"), List.of(), true,
                FolderRecord.DEFAULT_SEND_DELAY));
        agent.refresh();
        await(() -> agent.status().stream().anyMatch(s -> !s.problem().isEmpty()), "the failed sync is known");

        CliTestSupport.Result r = CliTestSupport.run("status");

        assertTrue(r.stdout().contains("folder: saves: retrying"), r.stdout());
        assertTrue(r.stdout().contains("  problem: cannot reach the server at 127.0.0.1:1"), r.stdout());
    }

    @Test
    void d5_136_statusWithNoAgentSaysSoAndListsPausedFolders() throws Exception {
        registry.add(new FolderRecord("id-1", "saves", folderPath("saves"), List.of(), false,
                FolderRecord.DEFAULT_SEND_DELAY));

        CliTestSupport.Result r = CliTestSupport.run("status");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("agent: not running"), r.stdout());
        assertTrue(r.stdout().contains("folder: saves: paused"), r.stdout());
    }

    @Test
    void d5_137_statusListsTheRecentErrorsFromTheLog() {
        ActivityLog log = ActivityLog.forState(state);
        log.write(ActivityLog.INFO, "saves: up to date");
        log.write(ActivityLog.ERROR, "saves: cannot reach the server at nas:7443");

        CliTestSupport.Result r = CliTestSupport.run("status");

        assertTrue(r.stdout().contains("recent errors:"), r.stdout());
        assertTrue(r.stdout().contains("saves: cannot reach the server at nas:7443"), r.stdout());
        assertFalse(r.stdout().contains("up to date"), r.stdout());
    }

    @Test
    void d5_138_statusWithAFolderNameShowsOnlyThatFolder() throws Exception {
        registry.add(new FolderRecord("id-1", "saves", folderPath("saves"), List.of(), false,
                FolderRecord.DEFAULT_SEND_DELAY));
        registry.add(new FolderRecord("id-2", "other", folderPath("other"), List.of(), false,
                FolderRecord.DEFAULT_SEND_DELAY));

        CliTestSupport.Result r = CliTestSupport.run("status", "saves");

        assertTrue(r.stdout().contains("folder: saves: paused"), r.stdout());
        assertFalse(r.stdout().contains("folder: other"), r.stdout());
    }

    @Test
    void d5_139_enrollIsRefusedWhileAnAgentRuns() throws Exception {
        startAgent();

        CliTestSupport.Result r = CliTestSupport.run("enroll", "127.0.0.1:1", "--token", "t", "--name", "pc");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("an agent is running"), r.stderr());
    }

    @Test
    void d5_140_folderRemoveWithoutYesIsRefusedWhileAnAgentRuns() throws Exception {
        startAgent();
        registry.add(new FolderRecord("id-1", "saves", folderPath("saves"), List.of(), false,
                FolderRecord.DEFAULT_SEND_DELAY));

        CliTestSupport.Result r = CliTestSupport.run("folder", "remove", "saves");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("--yes"), r.stderr());
        assertEquals(1, registry.findAll().size());
    }

    @Test
    void d5_141_logsRunsDirectlyWhileAnotherProcessHoldsTheState() throws Exception {
        Files.createDirectories(state);
        lock = StateLock.acquire(state);
        ActivityLog.forState(state).write(ActivityLog.INFO, "saves: sent 1 entries");

        CliTestSupport.Result logs = CliTestSupport.run("logs");

        assertEquals(0, logs.exitCode(), logs.stderr());
        assertTrue(logs.stdout().contains("saves: sent 1 entries"), logs.stdout());
    }

    @Test
    void d5_142_logsShowsTheLastLinesAskedFor() {
        ActivityLog log = ActivityLog.forState(state);
        for (int i = 1; i <= 5; i++) {
            log.write(ActivityLog.INFO, "line " + i);
        }

        CliTestSupport.Result r = CliTestSupport.run("logs", "-n", "2");

        assertFalse(r.stdout().contains("line 3"), r.stdout());
        assertTrue(r.stdout().contains("line 4") && r.stdout().contains("line 5"), r.stdout());
    }

    @Test
    void d5_143_logsWithNothingLoggedSaysSo() {
        CliTestSupport.Result r = CliTestSupport.run("logs");

        assertEquals(0, r.exitCode());
        assertTrue(r.stdout().contains("no activity logged yet"), r.stdout());
    }

    @Test
    void d5_144_theControlSocketIsOpenToItsOwnerOnly() throws Exception {
        startAgent();

        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(
                Files.getPosixFilePermissions(OneWriter.socketPath(state))));
    }
}
