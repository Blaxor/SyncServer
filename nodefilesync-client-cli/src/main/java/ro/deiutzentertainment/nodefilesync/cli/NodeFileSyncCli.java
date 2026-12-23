package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.UnmatchedArgumentException;
import ro.deiutzentertainment.nodefilesync.cli.agent.LogsCommand;
import ro.deiutzentertainment.nodefilesync.cli.agent.RunCommand;
import ro.deiutzentertainment.nodefilesync.cli.agent.StopCommand;
import ro.deiutzentertainment.nodefilesync.cli.autostart.InstallCommand;
import ro.deiutzentertainment.nodefilesync.cli.autostart.UninstallCommand;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderCommand;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncCommand;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;

/**
 * {@code nodefilesync <command>} entry point. Wires up the {@code folder} group
 * (add/list/exclude/...) plus top-level {@code check}, {@code status}, {@code enroll}, {@code sync}, {@code run}, {@code stop},
 * {@code install}, {@code uninstall} and {@code logs}.
 */
@Command(name = "nodefilesync",
        mixinStandardHelpOptions = true,
        version = "nodefilesync 1.0-SNAPSHOT",
        subcommands = {FolderCommand.class, CheckCommand.class, StatusCommand.class, EnrollCommand.class,
                SyncCommand.class, RunCommand.class, StopCommand.class, InstallCommand.class,
                UninstallCommand.class, LogsCommand.class})
public final class NodeFileSyncCli implements Runnable {

    @Override
    public void run() {
        System.out.println("Use --help to list commands.");
    }

    public static void main(String[] args) {
        System.exit(execute(List.of(args), false, null));
    }

    /**
     * Runs a command line. {@code served} is true inside the running agent, where commands run directly; {@code cwd}
     * is the folder relative paths in the command refer to there, or null for the process's own.
     */
    public static int execute(List<String> args, boolean served, Path cwd) {
        CommandLine cli = new CommandLine(new NodeFileSyncCli());
        cli.setExecutionStrategy(new ClientExecution(args, served, cwd));
        cli.setParameterExceptionHandler(NodeFileSyncCli::wrongArguments);
        cli.setExecutionExceptionHandler((e, command, parsed) -> failed(e));
        try {
            return cli.execute(args.toArray(String[]::new));
        } catch (RuntimeException e) {
            return failed(e);
        }
    }

    /** Prints why a command failed. */
    static int failed(Exception e) {
        String message = e.getMessage() == null ? e.toString() : e.getMessage();
        System.err.println(ErrorCode.of(e, ErrorCode.COMMAND_FAILED).in("error: " + message));
        return 1;
    }

    /** Prints what is wrong with the arguments and how the command is used. */
    private static int wrongArguments(ParameterException e, String[] args) {
        PrintWriter err = e.getCommandLine().getErr();
        err.println(ErrorCode.BAD_OPTION.in("error: " + e.getMessage()));
        if (!UnmatchedArgumentException.printSuggestions(e, err)) {
            e.getCommandLine().usage(err);
        }
        return e.getCommandLine().getCommandSpec().exitCodeOnInvalidInput();
    }
}
