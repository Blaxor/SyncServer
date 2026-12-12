package ro.deiutzentertainment.nodefilesync.server.cli;

import picocli.CommandLine.Mixin;

import java.io.PrintWriter;

/**
 * An {@code admin} command that reads or changes the server's state. {@link AdminExecution}
 * runs it inside the running server, or directly under the state lock when none runs.
 */
public abstract class AdminOperation {

    @Mixin
    StateOptions where;

    /** An operation that asks the person for confirmation before it changes anything. */
    interface Confirmed {
        /** True when the person already said yes on the command line. */
        boolean yes();

        /** What is about to happen, asked as a question. */
        String question();
    }

    /** @return the exit code */
    abstract int run(ServerServices services, PrintWriter out, PrintWriter err) throws Exception;
}
