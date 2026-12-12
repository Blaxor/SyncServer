package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import ro.deiutzentertainment.nodefilesync.cli.agent.RunCommand;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderCommand;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncCommand;

/**
 * {@code nodefilesync <command>} entry point. Wires up the {@code folder} group
 * (add/list/exclude/...) plus top-level {@code check}, {@code status}, {@code enroll}, {@code sync} and {@code run}.
 */
@Command(name = "nodefilesync",
        mixinStandardHelpOptions = true,
        version = "nodefilesync 1.0-SNAPSHOT",
        subcommands = {FolderCommand.class, CheckCommand.class, StatusCommand.class, EnrollCommand.class,
                SyncCommand.class, RunCommand.class})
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
