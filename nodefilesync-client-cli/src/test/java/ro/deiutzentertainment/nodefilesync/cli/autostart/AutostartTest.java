package ro.deiutzentertainment.nodefilesync.cli.autostart;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.NodeFileSyncCli;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutostartTest {

    @TempDir
    Path home;

    private final List<List<String>> ran = new ArrayList<>();
    private final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
    private final PrintStream out = new PrintStream(outBytes, true);
    private final PrintStream err = new PrintStream(errBytes, true);

    private static final Autostart.Launcher WINDOWS = new Autostart.Launcher(
            "C:\\Program Files\\Java\\jdk-25\\bin\\javaw.exe", "C:\\Tools\\nodefilesync\\nodefilesync.jar");
    private static final Autostart.Launcher LINUX = new Autostart.Launcher("/usr/bin/java", "/opt/nfs/nodefilesync.jar");

    private Autostart autostart(Autostart.Platform platform, Autostart.Launcher launcher, int exit) {
        return new Autostart(platform, launcher, home, command -> {
            ran.add(command);
            return exit;
        });
    }

    @Test
    void d5_111_theWindowsTaskRunsTheAgentWhenTheUserLogsOn() {
        List<String> create = Autostart.windowsCreate(WINDOWS);

        assertEquals(List.of("schtasks", "/Create", "/TN", "NodeFileSync", "/SC", "ONLOGON", "/RL", "LIMITED", "/F",
                "/TR", "\"C:\\Program Files\\Java\\jdk-25\\bin\\javaw.exe\" --enable-native-access=ALL-UNNAMED -jar"
                        + " \"C:\\Tools\\nodefilesync\\nodefilesync.jar\" run"), create);
    }

    @Test
    void d5_112_theWindowsCommandsToStartEndAndDeleteTheTask() {
        assertEquals(List.of("schtasks", "/Run", "/TN", "NodeFileSync"), Autostart.windowsStart());
        assertEquals(List.of("schtasks", "/End", "/TN", "NodeFileSync"), Autostart.windowsEnd());
        assertEquals(List.of("schtasks", "/Delete", "/TN", "NodeFileSync", "/F"), Autostart.windowsDelete());
    }

    @Test
    void d5_113_installOnWindowsCreatesTheTaskThenStartsIt() {
        int exit = autostart(Autostart.Platform.WINDOWS, WINDOWS, 0).install(out, err);

        assertEquals(0, exit);
        assertEquals(List.of(Autostart.windowsCreate(WINDOWS), Autostart.windowsStart()), ran);
    }

    @Test
    void d5_114_installOnWindowsFailsWhenTheTaskIsRefused() {
        int exit = autostart(Autostart.Platform.WINDOWS, WINDOWS, 1).install(out, err);

        assertEquals(1, exit);
        assertTrue(errBytes.toString().contains("Task Scheduler refused"), errBytes.toString());
        assertEquals(1, ran.size(), "the task was started although it was not created");
    }

    @Test
    void d5_115_uninstallOnWindowsEndsAndDeletesTheTask() {
        int exit = autostart(Autostart.Platform.WINDOWS, null, 0).uninstall(out, err);

        assertEquals(0, exit);
        assertEquals(List.of(Autostart.windowsEnd(), Autostart.windowsDelete()), ran);
    }

    @Test
    void d5_116_theSystemdUnitRunsTheAgentAndRestartsItOnFailure() {
        String unit = Autostart.systemdUnit(LINUX);

        assertTrue(unit.contains("ExecStart=\"/usr/bin/java\" \"--enable-native-access=ALL-UNNAMED\" \"-jar\""
                + " \"/opt/nfs/nodefilesync.jar\" \"run\"\n"), unit);
        assertTrue(unit.contains("Restart=on-failure\n"), unit);
        assertTrue(unit.contains("WantedBy=default.target\n"), unit);
        assertTrue(unit.contains("After=network-online.target\n"), unit);
    }

    @Test
    void d5_117_aPathWithASpaceStaysOneArgumentInTheUnit() {
        String unit = Autostart.systemdUnit(new Autostart.Launcher("/usr/bin/java", "/home/my user/nfs.jar"));

        assertTrue(unit.contains("\"/home/my user/nfs.jar\""), unit);
    }

    @Test
    void d5_118_installOnLinuxWritesTheUnitThenEnablesAndStartsIt() throws Exception {
        int exit = autostart(Autostart.Platform.LINUX, LINUX, 0).install(out, err);

        assertEquals(0, exit);
        Path unit = home.resolve(".config/systemd/user/nodefilesync.service");
        assertEquals(Autostart.systemdUnit(LINUX), Files.readString(unit));
        assertEquals(List.of(List.of("systemctl", "--user", "daemon-reload"),
                List.of("systemctl", "--user", "enable", "--now", "nodefilesync.service")), ran);
        assertTrue(outBytes.toString().contains("loginctl enable-linger"), outBytes.toString());
    }

    @Test
    void d5_119_installOnLinuxFailsWhenSystemctlRefusesTheUnit() {
        int exit = autostart(Autostart.Platform.LINUX, LINUX, 1).install(out, err);

        assertEquals(1, exit);
        assertTrue(errBytes.toString().contains("nodefilesync.service"), errBytes.toString());
    }

    @Test
    void d5_120_installOnLinuxWithoutSystemctlReportsItAndExitsNonZero() {
        Autostart autostart = new Autostart(Autostart.Platform.LINUX, LINUX, home, command -> {
            throw new IOException("Cannot run program \"systemctl\"");
        });

        assertEquals(1, autostart.install(out, err));
        assertTrue(errBytes.toString().contains("systemctl"), errBytes.toString());
    }

    @Test
    void d5_121_installTwiceReplacesTheUnit() throws Exception {
        autostart(Autostart.Platform.LINUX, LINUX, 0).install(out, err);
        Autostart.Launcher moved = new Autostart.Launcher("/usr/bin/java", "/opt/other/nodefilesync.jar");

        autostart(Autostart.Platform.LINUX, moved, 0).install(out, err);

        assertEquals(Autostart.systemdUnit(moved), Files.readString(home.resolve(".config/systemd/user/nodefilesync.service")));
    }

    @Test
    void d5_122_uninstallOnLinuxDisablesTheUnitAndDeletesTheFile() throws Exception {
        autostart(Autostart.Platform.LINUX, LINUX, 0).install(out, err);
        ran.clear();

        int exit = autostart(Autostart.Platform.LINUX, null, 0).uninstall(out, err);

        assertEquals(0, exit);
        assertFalse(Files.exists(home.resolve(".config/systemd/user/nodefilesync.service")));
        assertEquals(List.of(List.of("systemctl", "--user", "disable", "--now", "nodefilesync.service"),
                List.of("systemctl", "--user", "daemon-reload")), ran);
    }

    @Test
    void d5_123_uninstallWhenNothingWasInstalledChangesNothing() {
        int exit = autostart(Autostart.Platform.LINUX, null, 0).uninstall(out, err);

        assertEquals(0, exit);
        assertTrue(ran.isEmpty());
        assertTrue(outBytes.toString().contains("was installed"), outBytes.toString());
    }

    @Test
    void d5_124_aSystemWithoutSupportIsRefused() {
        Autostart autostart = autostart(Autostart.Platform.OTHER, LINUX, 0);

        assertEquals(1, autostart.install(out, err));
        assertEquals(1, autostart.uninstall(out, err));
        assertTrue(ran.isEmpty());
    }

    @Test
    void d5_125_theSystemIsToldFromItsName() {
        assertEquals(Autostart.Platform.WINDOWS, Autostart.platformOf("Windows 11"));
        assertEquals(Autostart.Platform.LINUX, Autostart.platformOf("Linux"));
        assertEquals(Autostart.Platform.OTHER, Autostart.platformOf("Mac OS X"));
    }

    @Test
    void d5_126_installRefusesToRunFromClassesInsteadOfAJar() {
        IOException e = assertThrows(IOException.class,
                () -> Autostart.currentLauncher(Autostart.Platform.LINUX, NodeFileSyncCli.class));

        assertTrue(e.getMessage().contains("jar"), e.getMessage());
    }
}
