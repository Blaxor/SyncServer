package ro.deiutzentertainment.nodefilesync.server.cli;

import picocli.CommandLine;
import picocli.CommandLine.ParseResult;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.io.PrintWriter;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * Runs the parsed command. An {@link AdminOperation} runs on {@code served} when this is the
 * running server handling a control-channel request; from the shell it is sent to the running
 * server, or run directly under the state lock if none runs.
 */
final class AdminExecution implements CommandLine.IExecutionStrategy {

    /** How long a command waits for a busy state folder. Tests shorten it. */
    static volatile Duration lockWait = StateLock.DEFAULT_WAIT;

    private final ServerServices served;
    private final List<String> argv;

    AdminExecution(ServerServices served, List<String> argv) {
        this.served = served;
        this.argv = List.copyOf(argv);
    }

    /** Asks the question and reads one line from the keyboard; only y or yes agrees. */
    private static boolean confirmed(String question, PrintWriter out) {
        out.print(question + " [y/N] ");
        out.flush();
        try {
            String line = new java.io.BufferedReader(new java.io.InputStreamReader(System.in)).readLine();
            return line != null && (line.trim().equalsIgnoreCase("y") || line.trim().equalsIgnoreCase("yes"));
        } catch (java.io.IOException e) {
            return false;
        }
    }

    @Override
    public int execute(ParseResult parseResult) {
        Integer help = CommandLine.executeHelpRequest(parseResult);
        if (help != null) {
            return help;
        }
        ParseResult leaf = parseResult;
        while (leaf.hasSubcommand()) {
            leaf = leaf.subcommand();
        }
        CommandLine command = leaf.commandSpec().commandLine();
        if (!(command.getCommand() instanceof AdminOperation op)) {
            return new CommandLine.RunLast().execute(parseResult);
        }
        PrintWriter out = command.getOut();
        PrintWriter err = command.getErr();
        List<String> forwarded = argv;
        if (op instanceof AdminOperation.Confirmed asks && !asks.yes()) {
            if (served != null || !confirmed(asks.question(), out)) {
                err.println(served != null
                        ? ErrorCode.NEEDS_YES.in("error: confirmation is needed; run the command again with --yes")
                        : "cancelled; nothing was changed");
                return 1;
            }
            forwarded = new java.util.ArrayList<>(argv);
            forwarded.add("--yes");
        }
        try {
            if (served != null) {
                return op.run(served, out, err);
            }
            OneWriter.Outcome outcome = OneWriter.run(op.where.state(), forwarded, lockWait, () -> {
                try (ServerServices direct = ServerServices.open(op.where.state(), op.where.files(), Clock.systemUTC())) {
                    return op.run(direct, out, err);
                }
            });
            return switch (outcome) {
                case OneWriter.Forwarded f -> {
                    out.print(f.response().getStdout());
                    err.print(f.response().getStderr());
                    yield f.response().getExitCode();
                }
                case OneWriter.RanDirect r -> r.exitCode();
                case OneWriter.NotAnswering n -> {
                    err.println(ErrorCode.STATE_LOCKED.in("error: " + n.message()));
                    yield 1;
                }
            };
        } catch (Exception e) {
            err.println(ErrorCode.of(e, ErrorCode.COMMAND_FAILED).in("error: " + e.getMessage()));
            return 1;
        } finally {
            out.flush();
            err.flush();
        }
    }
}
