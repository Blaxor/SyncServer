package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;

import java.util.concurrent.Callable;

/** {@code folder pause <name>}: stops the folder for now (sets {@link FolderRecord#enabled()} false). */
@Command(name = "pause", description = "Stops for now.")
public final class FolderPauseCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Override
    public Integer call() {
        return FolderEnabledToggle.set(name, false, "paused");
    }
}
