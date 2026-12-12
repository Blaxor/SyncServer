package ro.deiutzentertainment.nodefilesync.cli.autostart;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.agent.ActivityLog;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Autostart and log lessons: a unit the service manager accepts, clear failures, and a log that stays small. */
class SyncthingLessonsAutostartTest {

    private static final Autostart.Launcher LINUX = new Autostart.Launcher("/usr/bin/java", "/home/me/my tools/nodefilesync.jar");

    @TempDir
    Path home;

    @Test
    void theUnitIsAUserServiceStartedFromTheDefaultTargetWithAbsoluteQuotedPaths() {
        String unit = Autostart.systemdUnit(LINUX);

        assertTrue(unit.contains("[Install]\nWantedBy=default.target"), unit);
        assertFalse(unit.contains("User="), unit);
        assertTrue(unit.contains("ExecStart=\"/usr/bin/java\" \"--enable-native-access=ALL-UNNAMED\" \"-jar\""
                + " \"/home/me/my tools/nodefilesync.jar\" \"run\""), unit);
        assertTrue(unit.contains("Restart=on-failure"), unit);
    }

    @Test
    void installWritesTheUnitBeforeAskingTheServiceManagerToEnableAndStartIt() throws Exception {
        List<List<String>> ran = new ArrayList<>();
        Autostart autostart = new Autostart(Autostart.Platform.LINUX, LINUX, home, command -> {
            ran.add(command);
            assertTrue(Files.exists(home.resolve(".config/systemd/user/nodefilesync.service")), "unit file first");
            return 0;
        });

        int exit = autostart.install(new PrintStream(new ByteArrayOutputStream()), new PrintStream(new ByteArrayOutputStream()));

        assertEquals(0, exit);
        assertEquals(List.of("systemctl", "--user", "daemon-reload"), ran.get(0));
        assertEquals(List.of("systemctl", "--user", "enable", "--now", "nodefilesync.service"), ran.get(1));
    }

    @Test
    void installTellsHowToStartTheAgentAtBootWithoutALoginAndNamesTheUnitWhenRefused() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();

        new Autostart(Autostart.Platform.LINUX, LINUX, home, command -> 0).install(new PrintStream(out), new PrintStream(err));
        assertTrue(out.toString().contains("loginctl enable-linger"), out.toString());

        ByteArrayOutputStream refused = new ByteArrayOutputStream();
        int exit = new Autostart(Autostart.Platform.LINUX, LINUX, home, command -> 1)
                .install(new PrintStream(new ByteArrayOutputStream()), new PrintStream(refused));
        assertEquals(1, exit);
        assertTrue(refused.toString().contains("nodefilesync.service"), refused.toString());
    }

    @Test
    void theWindowsTaskCommandQuotesPathsWithSpacesSoItStartsFromProgramFiles() {
        List<String> create = Autostart.windowsCreate(new Autostart.Launcher(
                "C:\\Program Files\\Java\\bin\\javaw.exe", "C:\\My Tools\\nodefilesync.jar"));

        String run = create.get(create.size() - 1);
        assertTrue(run.startsWith("\"C:\\Program Files\\Java\\bin\\javaw.exe\""), run);
        assertTrue(run.contains("\"C:\\My Tools\\nodefilesync.jar\" run"), run);
    }

    @Test
    void aLogThatIsWrittenToWithoutEndStaysWithinItsFileCountAndSize(@TempDir Path dir) throws Exception {
        ActivityLog log = new ActivityLog(dir.resolve("agent.log"), 100_000, 3, Clock.systemUTC());

        for (int i = 0; i < 20_000; i++) {
            log.write(ActivityLog.ERROR, "saves: cannot reach the server " + i);
        }

        try (Stream<Path> files = Files.list(dir)) {
            List<Path> all = files.toList();
            assertTrue(all.size() <= 3, all.toString());
            long total = 0;
            for (Path p : all) {
                total += Files.size(p);
            }
            assertTrue(total <= 3 * 100_000L, "log bytes " + total);
        }
        assertEquals("saves: cannot reach the server 19999", log.tail(1).get(0).replaceAll("^\\S+ \\S+ ", ""));
    }
}
