package ro.deiutzentertainment.nodefilesync.server.cli;

import picocli.CommandLine;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Runs the server command line from the shell side and captures what it prints. */
final class AdminTestSupport {

    private AdminTestSupport() {
    }

    record Result(int exitCode, String stdout, String stderr) {
    }

    /** Runs {@code nodefilesync <args> --state <state> --files <files>}. */
    static Result admin(Path state, Path files, String... args) {
        List<String> argv = new ArrayList<>(Arrays.asList(args));
        argv.addAll(List.of("--state", state.toString(), "--files", files.toString()));
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        CommandLine cl = NodeFileSyncServerCli.commandLine(null, argv);
        cl.setOut(new PrintWriter(out, true));
        cl.setErr(new PrintWriter(err, true));
        int code = cl.execute(argv.toArray(String[]::new));
        return new Result(code, out.toString(), err.toString());
    }

    /** The value printed after {@code label} on its own line. */
    static String field(String stdout, String label) {
        return stdout.lines().filter(l -> l.startsWith(label + ":")).findFirst()
                .orElseThrow(() -> new AssertionError("no '" + label + "' in: " + stdout))
                .substring(label.length() + 1).trim();
    }
}
