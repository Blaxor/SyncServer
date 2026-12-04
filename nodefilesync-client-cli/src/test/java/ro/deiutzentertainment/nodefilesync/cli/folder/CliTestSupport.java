package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.NodeFileSyncCli;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.folder.JsonFileFolderRegistry;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Path;

/**
 * Shared test plumbing: a temp-dir-backed registry and captured stdout/stderr for each run.
 * Public (not package-private) so the top-level {@code check}/{@code status} command tests,
 * which live outside this package, can reuse it instead of duplicating it.
 */
public final class CliTestSupport {

    private CliTestSupport() {
    }

    public static FolderRegistry registry(Path tempDir) {
        FolderRegistry registry = new JsonFileFolderRegistry(tempDir.resolve("folders.json"));
        FolderRegistryLocator.setOverrideForTesting(registry);
        ClientStateRoot.setForTesting(tempDir.resolve("client-state"));
        return registry;
    }

    public static Result run(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        // Commands print via System.out/err directly (not the picocli-managed writer), so
        // redirect at that level rather than via CommandLine#setOut/setErr.
        System.setOut(new PrintStream(out, true));
        System.setErr(new PrintStream(err, true));
        try {
            CommandLine cli = new CommandLine(new NodeFileSyncCli());
            int exitCode = cli.execute(args);
            return new Result(exitCode, out.toString(), err.toString());
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    public record Result(int exitCode, String stdout, String stderr) {
    }
}
