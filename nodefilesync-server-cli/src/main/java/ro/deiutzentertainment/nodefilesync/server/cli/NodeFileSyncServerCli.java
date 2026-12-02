package ro.deiutzentertainment.nodefilesync.server.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;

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
        return cl;
    }

    @Override
    public void run() {
        CommandLine.usage(this, System.out);
    }
}
