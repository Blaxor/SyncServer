package ro.deiutzentertainment.nodefilesync.cli.autostart;

import picocli.CommandLine.Command;
import ro.deiutzentertainment.nodefilesync.cli.NodeFileSyncCli;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.Callable;

/** {@code install}: makes the agent start by itself (Task Scheduler on Windows, systemd user service on Linux). */
@Command(name = "install", description = "Makes the agent start by itself and starts it now.")
public final class InstallCommand implements Callable<Integer> {

    @Override
    public Integer call() {
        Autostart.Platform platform = Autostart.platformOf(System.getProperty("os.name", ""));
        Autostart.Launcher launcher;
        try {
            launcher = Autostart.currentLauncher(platform, NodeFileSyncCli.class);
        } catch (IOException e) {
            System.err.println(ErrorCode.AUTOSTART_NO_JAR.in("install: " + e.getMessage()));
            return 1;
        }
        return new Autostart(platform, launcher, Path.of(System.getProperty("user.home")), Autostart.processRunner())
                .install(System.out, System.err);
    }
}
