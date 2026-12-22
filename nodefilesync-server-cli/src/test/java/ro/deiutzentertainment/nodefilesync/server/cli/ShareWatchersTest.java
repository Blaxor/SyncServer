package ro.deiutzentertainment.nodefilesync.server.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.server.AlertLog;
import ro.deiutzentertainment.nodefilesync.server.Coordinator;
import ro.deiutzentertainment.nodefilesync.server.ServerFolderPathRules;
import ro.deiutzentertainment.nodefilesync.server.ShareJoiner;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.admin;

/** The server watches its shares' folders like a device and sends what is edited there, with no command. */
class ShareWatchersTest {

    @TempDir
    Path tmp;

    private Path state;
    private Path files;
    private Path share;
    private String id;
    private ServerServices services;
    private ShareWatchers watchers;
    private final ByteArrayOutputStream log = new ByteArrayOutputStream();

    @BeforeEach
    void setUp() throws Exception {
        state = Files.createDirectories(tmp.resolve("state"));
        files = Files.createDirectories(tmp.resolve("files"));
        AdminExecution.lockWait = Duration.ofMillis(300);
        services = ServerServices.open(state, files, Clock.systemUTC());
        id = new ShareJoiner(services.state(), new ServerFolderPathRules(files, state, Set.of()), new AlertLog())
                .join("Saves", "pc").folderId();
        share = files.resolve("Saves");
    }

    @AfterEach
    void tearDown() {
        if (watchers != null) {
            watchers.close();
        }
        services.close();
        AdminExecution.lockWait = StateLock.DEFAULT_WAIT;
    }

    private void startWatching() {
        AgentSettings settings = new AgentSettings(Duration.ofMillis(200), Duration.ofHours(1),
                Duration.ofMinutes(5), Duration.ZERO, Duration.ofMillis(100));
        PrintStream stream = new PrintStream(log, true);
        watchers = new ShareWatchers(services.state(), services.device(), settings, Duration.ofMillis(100),
                stream, stream);
        watchers.start();
    }

    private Optional<TFileMetadata> entry(String path) {
        return services.state().manifest(id).getFilesList().stream()
                .filter(f -> Coordinator.relativePath(f).equals(path)).findFirst();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("the server did not notice the change in time");
            }
            Thread.sleep(50);
        }
    }

    @Test
    void aNewFileIsSentWithNoCommand() throws Exception {
        startWatching();
        Thread.sleep(500);

        Files.writeString(share.resolve("slot1.sav"), "game one");

        await(() -> entry("slot1.sav").isPresent());
        assertEquals(8, entry("slot1.sav").orElseThrow().getSize());
    }

    @Test
    void anEditIsSentWithNoCommand() throws Exception {
        Files.writeString(share.resolve("slot1.sav"), "game one");
        startWatching();
        await(() -> entry("slot1.sav").isPresent());

        Files.writeString(share.resolve("slot1.sav"), "game one, saved again");

        await(() -> entry("slot1.sav").orElseThrow().getSize() == 21);
    }

    @Test
    void aDeleteIsSentAfterTheHoldWithNoCommand() throws Exception {
        Files.writeString(share.resolve("slot1.sav"), "game one");
        startWatching();
        await(() -> entry("slot1.sav").isPresent());

        Files.delete(share.resolve("slot1.sav"));

        // no device is a member, so the deletion note is dropped at once and the entry is gone
        await(() -> entry("slot1.sav").map(TFileMetadata::getDeleted).orElse(true));
        assertTrue(entry("slot1.sav").isEmpty() || entry("slot1.sav").get().getDeleted());
    }

    @Test
    void anEditMadeWhileTheServerWasNotWatchingIsFoundWhenItStarts() throws Exception {
        Files.writeString(share.resolve("slot1.sav"), "written while the server was down");

        startWatching();

        await(() -> entry("slot1.sav").isPresent());
    }

    @Test
    void aPausedShareIsNotWatchedUntilItIsResumed() throws Exception {
        startWatching();
        assertEquals(0, admin(state, files, "admin", "folder", "pause", "Saves").exitCode());
        watchers.refresh();
        Thread.sleep(600);

        Files.writeString(share.resolve("slot1.sav"), "written while paused");
        Thread.sleep(1500);
        assertTrue(entry("slot1.sav").isEmpty(), "nothing is sent while the share is paused");
        assertTrue(watchers.status().get(0).state().equals("paused"));

        assertEquals(0, admin(state, files, "admin", "folder", "resume", "Saves").exitCode());
        watchers.refresh();

        await(() -> entry("slot1.sav").isPresent());
    }

    @Test
    void pausingAnUnknownShareIsRefused() {
        AdminTestSupport.Result r = admin(state, files, "admin", "folder", "pause", "Nope");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no share named Nope"), r.stderr());
    }

    @Test
    void theStatusOfARunningServerShowsEachShareAndItsWatcher() throws Exception {
        services.close();
        ServerRuntime runtime = ServerRuntime.start(state, files, new InetSocketAddress("127.0.0.1", 0),
                Duration.ofSeconds(1));
        try {
            Thread.sleep(800);
            AdminTestSupport.Result running = admin(state, files, "admin", "status");
            assertEquals(0, running.exitCode(), running.stderr());
            assertTrue(running.stdout().contains("watcher: running"), running.stdout());
            assertTrue(running.stdout().matches("(?s).*Saves {2}(idle|syncing|starting).*"), running.stdout());

            admin(state, files, "admin", "folder", "pause", "Saves");
            assertTrue(admin(state, files, "admin", "status").stdout().contains("Saves  paused"));
        } finally {
            runtime.close();
        }
        services = ServerServices.open(state, files, Clock.systemUTC());
        AdminTestSupport.Result stopped = admin(state, files, "admin", "status");
        assertTrue(stopped.stdout().contains("watcher: not running"), stopped.stdout());
        assertFalse(stopped.stdout().contains("Saves  idle"), stopped.stdout());
    }
}
