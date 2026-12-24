package ro.deiutzentertainment.nodefilesync.cli.autostart;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Makes the agent start by itself: a Task Scheduler task that runs at logon on Windows, a systemd user service on
 * Linux. It builds the task or unit and the commands that register and remove it, and runs them.
 */
public final class Autostart {

    public static final String TASK_NAME = "NodeFileSync";
    public static final String UNIT_NAME = "nodefilesync.service";

    public enum Platform { WINDOWS, LINUX, OTHER }

    /** The java program and the jar that start the agent. */
    public record Launcher(String java, String jar) {
        /** The program and arguments that run the agent. */
        List<String> command() {
            return List.of(java, "--enable-native-access=ALL-UNNAMED", "-jar", jar, "run");
        }
    }

    /** Runs an operating system command and returns its exit code. */
    @FunctionalInterface
    public interface Runner {
        int run(List<String> command) throws IOException;
    }

    private final Platform platform;
    private final Launcher launcher;
    private final Path home;
    private final Runner runner;

    public Autostart(Platform platform, Launcher launcher, Path home, Runner runner) {
        this.platform = platform;
        this.launcher = launcher;
        this.home = home;
        this.runner = runner;
    }

    public static Platform platformOf(String osName) {
        String os = osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return Platform.WINDOWS;
        }
        return os.contains("linux") ? Platform.LINUX : Platform.OTHER;
    }

    /** The launcher for the running program: the java that runs it and the jar it was loaded from. */
    public static Launcher currentLauncher(Platform platform, Class<?> main) throws IOException {
        Path jar;
        try {
            jar = Path.of(main.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (java.net.URISyntaxException | RuntimeException e) {
            throw new IOException("cannot tell which jar runs this program", e);
        }
        if (!Files.isRegularFile(jar) || !jar.getFileName().toString().endsWith(".jar")) {
            throw new IOException("this program does not run from a jar (" + jar + "); install it from the packaged jar");
        }
        String program = platform == Platform.WINDOWS ? "javaw.exe" : "java";
        Path java = Path.of(System.getProperty("java.home"), "bin", program);
        return new Launcher(java.toString(), jar.toAbsolutePath().toString());
    }

    // ----- Windows -----

    /** The Task Scheduler command line a task gets: the program with its arguments, each quoted. */
    static String windowsTaskRun(Launcher launcher) {
        List<String> quoted = new ArrayList<>();
        for (String part : launcher.command()) {
            quoted.add(part.contains(" ") || part.endsWith(".exe") || part.endsWith(".jar") ? "\"" + part + "\"" : part);
        }
        return String.join(" ", quoted);
    }

    /** {@code schtasks} arguments that create (or replace) the task that starts the agent when the user logs on. */
    static List<String> windowsCreate(Launcher launcher) {
        return List.of("schtasks", "/Create", "/TN", TASK_NAME, "/SC", "ONLOGON", "/RL", "LIMITED", "/F",
                "/TR", windowsTaskRun(launcher));
    }

    static List<String> windowsStart() {
        return List.of("schtasks", "/Run", "/TN", TASK_NAME);
    }

    static List<String> windowsEnd() {
        return List.of("schtasks", "/End", "/TN", TASK_NAME);
    }

    static List<String> windowsDelete() {
        return List.of("schtasks", "/Delete", "/TN", TASK_NAME, "/F");
    }

    // ----- Linux -----

    /** The text of the systemd user unit that runs the agent and starts it again if it fails. */
    static String systemdUnit(Launcher launcher) {
        List<String> quoted = new ArrayList<>();
        for (String part : launcher.command()) {
            quoted.add("\"" + part.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
        }
        return "[Unit]\n"
                + "Description=NodeFileSync agent\n"
                + "After=network-online.target\n"
                + "Wants=network-online.target\n"
                + "\n"
                + "[Service]\n"
                + "ExecStart=" + String.join(" ", quoted) + "\n"
                + "Restart=on-failure\n"
                + "RestartSec=10\n"
                + "\n"
                + "[Install]\n"
                + "WantedBy=default.target\n";
    }

    /** Where the user unit file goes. */
    Path unitFile() {
        return home.resolve(".config").resolve("systemd").resolve("user").resolve(UNIT_NAME);
    }

    static List<String> systemctl(String... arguments) {
        List<String> command = new ArrayList<>(List.of("systemctl", "--user"));
        command.addAll(List.of(arguments));
        return command;
    }

    // ----- install and uninstall -----

    /** Registers the agent to start by itself and starts it now; returns 0 on success. */
    public int install(PrintStream out, PrintStream err) {
        try {
            switch (platform) {
                case WINDOWS -> {
                    if (runner.run(windowsCreate(launcher)) != 0) {
                        err.println(ErrorCode.AUTOSTART_REFUSED.in(
                                "install: Task Scheduler refused the task " + TASK_NAME));
                        return 1;
                    }
                    runner.run(windowsStart());
                    out.println("installed: the agent starts when you log on to Windows, and has been started now");
                }
                case LINUX -> {
                    Path unit = unitFile();
                    Files.createDirectories(unit.getParent());
                    Files.writeString(unit, systemdUnit(launcher), StandardCharsets.UTF_8);
                    if (runner.run(systemctl("daemon-reload")) != 0
                            || runner.run(systemctl("enable", "--now", UNIT_NAME)) != 0) {
                        err.println(ErrorCode.AUTOSTART_REFUSED.in(
                                "install: systemctl --user did not accept " + UNIT_NAME + "; the unit file is at "
                                        + unit));
                        return 1;
                    }
                    out.println("installed: " + unit + "; the agent has been started");
                    out.println("to start it at boot without logging in, run once: loginctl enable-linger");
                }
                default -> {
                    err.println(ErrorCode.AUTOSTART_UNSUPPORTED.in(
                            "install: automatic start is supported on Windows and Linux only"));
                    return 1;
                }
            }
            return 0;
        } catch (IOException e) {
            err.println(ErrorCode.AUTOSTART_FAILED.in("install: " + e.getMessage()));
            return 1;
        }
    }

    /** Stops the agent from starting by itself and stops it; returns 0 on success, also when it was not installed. */
    public int uninstall(PrintStream out, PrintStream err) {
        try {
            switch (platform) {
                case WINDOWS -> {
                    runner.run(windowsEnd());
                    if (runner.run(windowsDelete()) != 0) {
                        out.println("uninstalled: no task " + TASK_NAME + " was registered");
                        return 0;
                    }
                    out.println("uninstalled: the agent no longer starts when you log on");
                }
                case LINUX -> {
                    Path unit = unitFile();
                    if (!Files.exists(unit)) {
                        out.println("uninstalled: no unit " + UNIT_NAME + " was installed");
                        return 0;
                    }
                    runner.run(systemctl("disable", "--now", UNIT_NAME));
                    Files.delete(unit);
                    runner.run(systemctl("daemon-reload"));
                    out.println("uninstalled: " + unit + " removed; the agent no longer starts by itself");
                }
                default -> {
                    err.println(ErrorCode.AUTOSTART_UNSUPPORTED.in(
                            "uninstall: automatic start is supported on Windows and Linux only"));
                    return 1;
                }
            }
            return 0;
        } catch (IOException e) {
            err.println(ErrorCode.AUTOSTART_FAILED.in("uninstall: " + e.getMessage()));
            return 1;
        }
    }

    /** Runs commands as operating system processes, passing their output on. */
    public static Runner processRunner() {
        return command -> {
            Process process = new ProcessBuilder(command).inheritIO().start();
            try {
                return process.waitFor();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                process.destroy();
                throw new IOException("interrupted while running " + command.get(0), e);
            }
        };
    }
}
