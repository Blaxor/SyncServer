package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderCommand;

/**
 * {@code nodefilesync <command>} entry point. Wires up the {@code folder} group
 * (add/list/exclude) plus top-level {@code check}, {@code status} and {@code enroll}. {@code access}, {@code sync} and the rest land with their own deliverables.
 */
@Command(name = "nodefilesync",
        mixinStandardHelpOptions = true,
        version = "nodefilesync 1.0-SNAPSHOT",
        subcommands = {FolderCommand.class, CheckCommand.class, StatusCommand.class, EnrollCommand.class})
public final class NodeFileSyncCli implements Runnable {

    @Override
    public void run() {
        System.out.println("Use --help to list commands.");
    }

    public static void main(String[] args) {
        int exitCode = new CommandLine(new NodeFileSyncCli()).execute(args);
        System.exit(exitCode);
    }
}
