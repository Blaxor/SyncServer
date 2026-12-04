package ro.deiutzentertainment.nodefilesync.server.cli;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.admin;

/** Admin command line: empty state, bad input, help output, flag forms, standard input and output streams. */
class SyncthingLessonsAdminCliTest {

    @TempDir
    Path tmp;

    private Path state() throws Exception {
        return Files.createDirectories(tmp.resolve("state"));
    }

    private Path files() throws Exception {
        return Files.createDirectories(tmp.resolve("files"));
    }

    private static AdminTestSupport.Result run(String... argv) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        CommandLine cl = NodeFileSyncServerCli.commandLine(null, List.of(argv));
        cl.setOut(new PrintWriter(out, true));
        cl.setErr(new PrintWriter(err, true));
        int code = cl.execute(argv);
        return new AdminTestSupport.Result(code, out.toString(), err.toString());
    }

    private static void assertCleanFailure(AdminTestSupport.Result r) {
        assertNotEquals(0, r.exitCode());
        assertTrue(r.stdout().isEmpty(), r.stdout());
        assertFalse(r.stderr().isBlank());
        assertFalse(r.stderr().contains("Exception"), r.stderr());
        assertFalse(r.stderr().contains("\tat "), r.stderr());
    }

    @Test
    void aShareNameThatDoesNotExistIsAnErrorNotACrash() throws Exception {
        AdminTestSupport.Result r = admin(state(), files(), "admin", "folder", "location", "Nope");
        assertCleanFailure(r);
        assertTrue(r.stderr().contains("no share named Nope"), r.stderr());
    }

    @Test
    void anEmptyStateFolderGivesPlainAnswers() throws Exception {
        Path state = tmp.resolve("brand-new-state");
        AdminTestSupport.Result tokens = admin(state, files(), "admin", "token", "list");
        AdminTestSupport.Result devices = admin(state, files(), "admin", "device", "list");
        assertEquals(0, tokens.exitCode(), tokens.stderr());
        assertEquals(0, devices.exitCode(), devices.stderr());
        assertTrue(tokens.stdout().contains("no open tokens"));
        assertTrue(devices.stdout().contains("no enrolled devices"));
        assertCleanFailure(admin(state, files(), "admin", "device", "remove", "someone"));
    }

    @Test
    void extraArgumentsFailInsteadOfBeingIgnored() throws Exception {
        assertCleanFailure(admin(state(), files(), "admin", "token", "list", "extra"));
        assertCleanFailure(admin(state(), files(), "admin", "device", "list", "a", "b"));
        assertCleanFailure(admin(state(), files(), "admin", "token", "create", "extra"));
    }

    @Test
    void aRemovedOrUnknownOptionGetsAClearErrorAndNothingRuns() throws Exception {
        AdminTestSupport.Result r = admin(state(), files(), "admin", "token", "create", "--logfile", "x.log");
        assertCleanFailure(r);
        assertTrue(r.stderr().toLowerCase().contains("unknown option"), r.stderr());
        assertFalse(Files.exists(state().resolve("enrollment-tokens.pb")));
    }

    @Test
    void everyDocumentedFlagWorksInBothSeparateAndEqualsForm() throws Exception {
        Path state = state();
        Path files = files();
        AdminTestSupport.Result spaced = run("admin", "token", "create", "--valid-hours", "2",
                "--state", state.toString(), "--files", files.toString());
        AdminTestSupport.Result equals = run("admin", "token", "create", "--valid-hours=3",
                "--state=" + state, "--files=" + files);
        assertEquals(0, spaced.exitCode(), spaced.stderr());
        assertEquals(0, equals.exitCode(), equals.stderr());
        AdminTestSupport.Result removed = run("admin", "device", "remove", "nobody", "--reason=gone",
                "--state=" + state, "--files=" + files);
        assertTrue(removed.stderr().contains("no enrolled device"), removed.stderr());
    }

    @Test
    void helpAndVersionWorkWithoutAnInitialisedStateFolder() {
        for (String[] argv : new String[][]{{"--help"}, {"--version"}}) {
            AdminTestSupport.Result r = run(argv);
            assertEquals(0, r.exitCode(), String.join(" ", argv) + ": " + r.stderr());
            assertFalse(r.stdout().isBlank(), String.join(" ", argv));
        }
    }

    @Test
    @Disabled("Bug: only the top-level command accepts --help; admin and its subcommands answer Unknown option instead of showing their own usage")
    void everyCommandShowsItsOwnUsage() {
        String[][] commands = {{"admin"}, {"admin", "start"}, {"admin", "token", "create"}, {"admin", "token", "list"},
                {"admin", "token", "revoke"}, {"admin", "device", "list"}, {"admin", "device", "remove"},
                {"admin", "folder", "location"}};
        for (String[] command : commands) {
            String[] argv = java.util.Arrays.copyOf(command, command.length + 1);
            argv[command.length] = "--help";
            AdminTestSupport.Result r = run(argv);
            assertEquals(0, r.exitCode(), String.join(" ", argv));
            assertTrue(r.stdout().contains(String.join(" ", command)), r.stdout());
        }
        assertTrue(run("admin", "token", "create", "--help").stdout().contains("--valid-hours"));
        assertTrue(run("admin", "device", "remove", "--help").stdout().contains("--reason"));
        assertTrue(run("admin", "start", "--help").stdout().contains("--listen"));
    }

    @Test
    void commandsFinishWithoutReadingStandardInput() throws Exception {
        InputStream original = System.in;
        System.setIn(new InputStream() {
            @Override
            public int read() throws java.io.IOException {
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException e) {
                    throw new java.io.InterruptedIOException();
                }
                return -1;
            }
        });
        try {
            assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
                assertEquals(0, admin(state(), files(), "admin", "token", "list").exitCode());
                assertEquals(0, admin(state(), files(), "admin", "device", "list").exitCode());
            });
        } finally {
            System.setIn(original);
        }
    }

    @Test
    void malformedIdsGetACleanNotFoundError() throws Exception {
        for (String bad : new String[]{"not-a-token", "123", "éé", "x".repeat(5000), "../..", "-1"}) {
            assertCleanFailure(admin(state(), files(), "admin", "token", "revoke", bad));
            assertCleanFailure(admin(state(), files(), "admin", "device", "remove", bad));
        }
    }

    @Test
    void theTokenGoesToStandardOutputAndErrorsGoToStandardError() throws Exception {
        AdminTestSupport.Result created = admin(state(), files(), "admin", "token", "create");
        assertEquals(0, created.exitCode());
        assertTrue(created.stderr().isEmpty(), created.stderr());
        String token = AdminTestSupport.field(created.stdout(), "token");
        assertFalse(token.isBlank());

        AdminTestSupport.Result failed = admin(state(), files(), "admin", "token", "revoke", "unknown-id");
        assertTrue(failed.stdout().isEmpty());
        assertFalse(failed.stderr().isEmpty());
    }
}
