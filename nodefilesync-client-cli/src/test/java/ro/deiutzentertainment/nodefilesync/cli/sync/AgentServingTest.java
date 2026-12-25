package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.Channel;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.RequestHeaders;
import ro.deiutzentertainment.nodefilesync.cli.agent.RunningAgent;
import ro.deiutzentertainment.nodefilesync.cli.agent.SyncAgent;
import ro.deiutzentertainment.nodefilesync.cli.folder.CliTestSupport;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerServer;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.folder.InMemoryFolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TAnnouncePeerRequest;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The running agent gives its files to other devices and says which devices it stopped asking. */
class AgentServingTest extends SwarmTestBase {

    private static final int BIG = 1024 * 1024;
    private static final Duration SOON = Duration.ofMillis(300);
    private static final Duration NEVER = Duration.ofHours(1);

    private final List<SyncAgent> agents = new ArrayList<>();
    private final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
    private final PrintStream quiet = new PrintStream(new ByteArrayOutputStream(), true);
    private final PrintStream err = new PrintStream(errBytes, true);

    @AfterEach
    void stopAgents() {
        agents.forEach(SyncAgent::close);
        RunningAgent.clear();
        FolderRegistryLocator.setOverrideForTesting(null);
        ClientStateRoot.setForTesting(null);
    }

    private static FolderRecord docs(Device d, Duration sendDelay) {
        return new FolderRecord(FOLDER_ID, "Docs", d.dir, List.of(), true, sendDelay);
    }

    /** Starts an agent for the folder Docs that opens the given port (0 picks a free one), and waits for its first sync. */
    private SyncAgent run(Device d, FolderRegistry registry, Channel channel, int port) throws Exception {
        AgentSettings settings = new AgentSettings(Duration.ofMillis(500), Duration.ofHours(1),
                Duration.ofMinutes(5), Duration.ofSeconds(1), Duration.ofMillis(100));
        PeerServer peers = new PeerServer(port, d.channel, d.credentials, Clock.systemUTC(), err);
        SyncAgent agent = new SyncAgent(registry, d.state, channel, d.credentials, settings, quiet, err, peers);
        agents.add(agent);
        agent.start();
        await(() -> agent.status().stream().anyMatch(s -> s.lastSync() != null && s.watching()), "first sync");
        return agent;
    }

    private SyncAgent run(Device d, Duration sendDelay) throws Exception {
        FolderRegistry registry = new InMemoryFolderRegistry();
        registry.add(docs(d, sendDelay));
        return run(d, registry, d.channel, 0);
    }

    private static void await(BooleanSupplier condition, String what) throws Exception {
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < end, "not true within 20 seconds: " + what);
            Thread.sleep(25);
        }
    }

    private static List<String> skipped(SyncAgent agent) {
        return agent.status().stream().map(FolderStatus::skippedDevices).flatMap(List::stream).toList();
    }

    @Test
    void aRunningAgentGivesItsFilesToAnotherDevice() throws Exception {
        byte[] save = content(1, BIG);
        laptop.sync();
        Files.write(pc.file("world.sav"), save);
        run(pc, SOON);
        await(() -> peersOf(laptop).contains("pc"), "pc is listed");
        serverAnswers(laptop, id -> noConnection());

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void aPausedFolderIsNoLongerGivenAway() throws Exception {
        laptop.sync();
        Files.write(pc.file("world.sav"), content(1, BIG));
        FolderRegistry registry = new InMemoryFolderRegistry();
        registry.add(docs(pc, SOON));
        SyncAgent agent = run(pc, registry, pc.channel, 0);
        await(() -> peersOf(laptop).contains("pc"), "pc is listed");
        registry.update(docs(pc, SOON).withEnabled(false));
        await(() -> agent.status().isEmpty(), "the folder is paused");
        serverAnswers(laptop, id -> noConnection());

        assertThrows(StatusRuntimeException.class, laptop::sync);

        assertFalse(Files.exists(laptop.file("world.sav")));
    }

    @Test
    void aResumedFolderIsGivenAwayAgain() throws Exception {
        byte[] save = content(1, BIG);
        laptop.sync();
        Files.write(pc.file("world.sav"), save);
        FolderRegistry registry = new InMemoryFolderRegistry();
        registry.add(docs(pc, SOON));
        SyncAgent agent = run(pc, registry, pc.channel, 0);
        await(() -> peersOf(laptop).contains("pc"), "pc is listed");
        registry.update(docs(pc, SOON).withEnabled(false));
        await(() -> agent.status().isEmpty(), "the folder is paused");
        registry.update(docs(pc, SOON));
        await(() -> agent.status().stream().anyMatch(s -> s.lastSync() != null), "the folder is resumed");
        serverAnswers(laptop, id -> noConnection());

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void aStoppedAgentIsNoLongerListed() throws Exception {
        laptop.sync();
        SyncAgent agent = run(pc, SOON);
        await(() -> peersOf(laptop).contains("pc"), "pc is listed");

        agent.close();

        assertEquals(List.of(), peersOf(laptop));
    }

    @Test
    void askingForAChangedFileMakesTheAgentLookAtTheFolderAgain() throws Exception {
        laptop.sync();
        Files.write(pc.file("world.sav"), content(1, BIG));
        run(pc, NEVER);
        await(() -> peersOf(laptop).contains("pc"), "pc is listed");
        long before = serverVersion();
        Files.write(pc.file("world.sav"), content(2, BIG + 1));
        serverAnswers(laptop, id -> noConnection());

        assertThrows(StatusRuntimeException.class, laptop::sync);

        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (serverVersion() == before) {
            assertTrue(System.nanoTime() < end, "the changed file was not sent");
            Thread.sleep(25);
        }
    }

    @Test
    void anAgentWhosePortIsTakenSaysSoAndStillSyncs() throws Exception {
        try (ServerSocket taken = new ServerSocket(0)) {
            Files.writeString(pc.file("a.txt"), "one");
            FolderRegistry registry = new InMemoryFolderRegistry();
            registry.add(docs(pc, SOON));

            run(pc, registry, pc.channel, taken.getLocalPort());

            assertTrue(errBytes.toString().contains(ErrorCode.PEER_PORT_UNAVAILABLE.id()), errBytes.toString());
            assertEquals("one", Files.readString(onServer("a.txt")));
        }
    }

    @Test
    void statusShowsADeviceThatFailedUntilASyncDoesWithoutTheFailure() throws Exception {
        pc.sync();
        Files.write(pc.file("a.txt"), content(1, 1000));
        pc.sync();
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        announce(pc, closedPort);
        // The server is slow here, so that the other device is found missing before the download is over.
        Channel slow = answering(laptop, id -> {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return null;
        });
        FolderRegistry registry = CliTestSupport.registry(tmp.resolve("cli"));
        registry.add(docs(laptop, SOON));

        SyncAgent agent = run(laptop, registry, slow, 0);
        RunningAgent.set(agent);

        await(() -> skipped(agent).equals(List.of("pc")), "pc is shown as skipped");
        await(() -> agent.status().getFirst().state().equals("idle"), "the folder is idle");
        String shown = CliTestSupport.run("status").stdout();
        assertTrue(shown.contains("  not downloading from: pc"), shown);

        announce(pc, 0);
        Files.write(pc.file("b.txt"), content(2, 1000));
        pc.sync();
        await(() -> skipped(agent).isEmpty() && Files.exists(laptop.file("b.txt")), "pc is no longer shown");
        assertFalse(CliTestSupport.run("status").stdout().contains("not downloading from"));
    }

    private static void announce(Device d, int port) {
        SyncServiceGrpc.newBlockingStub(d.channel).announcePeer(TAnnouncePeerRequest.newBuilder()
                .setHeader(RequestHeaders.of(d.credentials, Clock.systemUTC())).setPort(port).build());
    }
}
