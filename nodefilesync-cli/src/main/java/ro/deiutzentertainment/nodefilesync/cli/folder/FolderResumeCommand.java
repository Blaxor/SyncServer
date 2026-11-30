package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;

import java.util.concurrent.Callable;

/** {@code folder resume <name>}: catches up (sets {@link FolderRecord#enabled()} true). */
@Command(name = "resume", description = "Catches up.")
public final class FolderResumeCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Override
    public Integer call() {
        return FolderEnabledToggle.set(name, true, "resumed");
    }
}
