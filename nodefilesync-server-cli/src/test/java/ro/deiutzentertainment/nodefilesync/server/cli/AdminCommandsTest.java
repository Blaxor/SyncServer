package ro.deiutzentertainment.nodefilesync.server.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.server.AlertLog;
import ro.deiutzentertainment.nodefilesync.server.DeviceRegistry;
import ro.deiutzentertainment.nodefilesync.server.ServerFolderPathRules;
import ro.deiutzentertainment.nodefilesync.server.ServerState;
import ro.deiutzentertainment.nodefilesync.server.ShareJoiner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.admin;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.field;

/** The admin commands run directly on the state folder when no server is running. */
class AdminCommandsTest {

    @TempDir
    Path tmp;

    private Path state;
    private Path files;

    @BeforeEach
    void setUp() throws Exception {
        state = Files.createDirectories(tmp.resolve("state"));
        files = Files.createDirectories(tmp.resolve("files"));
        AdminExecution.lockWait = Duration.ofMillis(300);
    }

    @AfterEach
    void tearDown() {
        AdminExecution.lockWait = StateLock.DEFAULT_WAIT;
    }

    @Test
    void aCreatedTokenIsListedAndCanBeRevoked() {
        AdminTestSupport.Result created = admin(state, files, "admin", "token", "create");
        assertEquals(0, created.exitCode(), created.stderr());
        String id = field(created.stdout(), "id");
        assertFalse(field(created.stdout(), "token").isBlank());
        assertTrue(created.stdout().contains("nodefilesync enroll"));

        AdminTestSupport.Result listed = admin(state, files, "admin", "token", "list");
        assertTrue(listed.stdout().contains(id), listed.stdout());

        assertEquals(0, admin(state, files, "admin", "token", "revoke", id).exitCode());
        assertEquals("no open tokens", admin(state, files, "admin", "token", "list").stdout().trim());
    }

    @Test
    void revokingAnUnknownTokenFails() {
        AdminTestSupport.Result r = admin(state, files, "admin", "token", "revoke", "abcd1234");
        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no open token"), r.stderr());
    }

    @Test
    void aTokenMustBeValidForAtLeastOneHour() {
        AdminTestSupport.Result r = admin(state, files, "admin", "token", "create", "--valid-hours", "0");
        assertEquals(2, r.exitCode());
        assertEquals("no open tokens", admin(state, files, "admin", "token", "list").stdout().trim());
    }

    @Test
    void devicesAreListedAndRemovedByName() throws Exception {
        DeviceRegistry registry = new DeviceRegistry(state, Clock.systemUTC());
        registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Laptop");

        AdminTestSupport.Result listed = admin(state, files, "admin", "device", "list");
        assertTrue(listed.stdout().contains("Laptop"), listed.stdout());

        AdminTestSupport.Result removed = admin(state, files, "admin", "device", "remove", "laptop", "--reason", "sold");
        assertEquals(0, removed.exitCode(), removed.stderr());
        assertTrue(removed.stdout().contains("Tailscale"), removed.stdout());
        assertEquals("no enrolled devices", admin(state, files, "admin", "device", "list").stdout().trim());
    }

    @Test
    void deviceListShowsEachClockOffsetAndFlagsOneBeyondTheLimit() throws Exception {
        DeviceRegistry registry = new DeviceRegistry(state, Clock.systemUTC());
        DeviceRegistry.Enrollment fast = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Fast");
        DeviceRegistry.Enrollment fine = registry.enroll(registry.createToken(Duration.ofHours(1)).token(), "Fine");
        registry.authenticate(fast.deviceId(), fast.secret(), System.currentTimeMillis() + 600_000);
        registry.authenticate(fine.deviceId(), fine.secret(), System.currentTimeMillis() + 60_000);
        registry.flush();

        String out = admin(state, files, "admin", "device", "list").stdout();

        String fastLine = out.lines().filter(l -> l.startsWith("Fast")).findFirst().orElseThrow();
        String fineLine = out.lines().filter(l -> l.startsWith("Fine")).findFirst().orElseThrow();
        assertTrue(fastLine.contains("ahead of the server") && fastLine.contains("clock warning"), fastLine);
        assertTrue(fineLine.contains("ahead of the server") && !fineLine.contains("clock warning"), fineLine);
    }

    @Test
    void clockWarningLimitComesFromTheEnvironmentWithFiveMinutesByDefault() {
        assertEquals(Duration.ofMinutes(5), ServerServices.clockWarning(java.util.Map.of()));
        assertEquals(Duration.ofMinutes(12),
                ServerServices.clockWarning(java.util.Map.of("NODEFILESYNC_CLOCK_WARNING_MINUTES", "12")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ServerServices.clockWarning(java.util.Map.of("NODEFILESYNC_CLOCK_WARNING_MINUTES", "-1")));
    }

    @Test
    void removingAnUnknownDeviceFails() {
        AdminTestSupport.Result r = admin(state, files, "admin", "device", "remove", "Ghost");
        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("Ghost"), r.stderr());
    }

    @Test
    void folderLocationPrintsAndMovesAShare() throws Exception {
        ServerState serverState = new ServerState(state);
        new ShareJoiner(serverState, new ServerFolderPathRules(files, state, Set.of()), new AlertLog())
                .join("Saves", "pc");
        Files.writeString(files.resolve("Saves/a.txt"), "alpha");

        AdminTestSupport.Result shown = admin(state, files, "admin", "folder", "location", "saves");
        assertEquals(files.resolve("Saves").toString(), shown.stdout().trim());

        Path dest = Files.createDirectories(files.resolve("Moved"));
        AdminTestSupport.Result moved = admin(state, files, "admin", "folder", "location", "Saves", dest.toString());
        assertEquals(0, moved.exitCode(), moved.stderr());
        assertEquals("alpha", Files.readString(dest.resolve("a.txt")));
        assertEquals(dest.toString(), admin(state, files, "admin", "folder", "location", "Saves").stdout().trim());
    }

    @Test
    void folderLocationOfAnUnknownShareFails() {
        AdminTestSupport.Result r = admin(state, files, "admin", "folder", "location", "Nope");
        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no share named Nope"), r.stderr());
    }

    @Test
    void aCommandFailsWithoutChangesWhenTheLockIsHeldAndNothingAnswers() throws Exception {
        try (StateLock ignored = StateLock.acquire(state)) {
            AdminTestSupport.Result r = admin(state, files, "admin", "token", "create");
            assertEquals(1, r.exitCode());
            assertTrue(r.stderr().contains("nothing was changed"), r.stderr());
        }
        assertEquals("no open tokens", admin(state, files, "admin", "token", "list").stdout().trim());
    }
}
