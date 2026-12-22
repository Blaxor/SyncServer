package ro.deiutzentertainment.nodefilesync.cli.autostart;

import picocli.CommandLine.Command;

import java.nio.file.Path;
import java.util.concurrent.Callable;

/** {@code uninstall}: stops the agent from starting by itself. */
@Command(name = "uninstall", description = "Stops the agent from starting by itself and stops it.")
public final class UninstallCommand implements Callable<Integer> {

    @Override
    public Integer call() {
        Autostart.Platform platform = Autostart.platformOf(System.getProperty("os.name", ""));
        return new Autostart(platform, null, Path.of(System.getProperty("user.home")), Autostart.processRunner())
                .uninstall(System.out, System.err);
    }
}
