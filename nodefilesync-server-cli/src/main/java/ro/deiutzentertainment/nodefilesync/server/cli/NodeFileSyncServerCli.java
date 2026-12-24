package ro.deiutzentertainment.nodefilesync.server.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.UnmatchedArgumentException;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.List;

/** Entry point of the server command line: {@code nodefilesync admin ...}. */
@Command(name = "nodefilesync", mixinStandardHelpOptions = true, version = "NodeFileSync server",
        description = "NodeFileSync server", subcommands = AdminCommand.class)
public final class NodeFileSyncServerCli implements Runnable {

    public static void main(String[] args) {
        System.exit(commandLine(null, Arrays.asList(args)).execute(args));
    }

    /**
     * The command line for one run.
     *
     * @param served the running server's services when this run handles a control-channel request, else null
     * @param argv   the arguments that will be executed, sent on to the running server if there is one
     */
    static CommandLine commandLine(ServerServices served, List<String> argv) {
        CommandLine cl = new CommandLine(new NodeFileSyncServerCli());
        cl.setExecutionStrategy(new AdminExecution(served, argv));
        cl.setParameterExceptionHandler(NodeFileSyncServerCli::wrongArguments);
        return cl;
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

    @Override
    public void run() {
        CommandLine.usage(this, System.out);
    }
}
