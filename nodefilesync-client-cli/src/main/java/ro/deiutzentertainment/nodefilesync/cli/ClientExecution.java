package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine;
import picocli.CommandLine.ParseResult;
import ro.deiutzentertainment.nodefilesync.cli.agent.AgentControl;
import ro.deiutzentertainment.nodefilesync.cli.agent.RunCommand;
import ro.deiutzentertainment.nodefilesync.cli.autostart.InstallCommand;
import ro.deiutzentertainment.nodefilesync.cli.autostart.UninstallCommand;
import ro.deiutzentertainment.nodefilesync.cli.agent.LogsCommand;
import ro.deiutzentertainment.nodefilesync.cli.agent.StopCommand;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRemoveCommand;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Runs the parsed command under the one-writer rule. A command that works on the device's state goes to the
 * running agent when there is one, and otherwise runs here under the state lock; inside the agent
 * ({@code served}) it simply runs. Commands that do not touch the state run as they are.
 */
final class ClientExecution implements CommandLine.IExecutionStrategy {

    /** How long a command waits for a busy state folder. Tests shorten it. */
    static volatile Duration lockWait = StateLock.DEFAULT_WAIT;

    private static final Set<Class<?>> NOT_FORWARDED = Set.of(RunCommand.class, EnrollCommand.class,
            CheckCommand.class, StopCommand.class, InstallCommand.class, UninstallCommand.class, LogsCommand.class);

    private final List<String> argv;
    private final boolean served;
    private final Path cwd;

    ClientExecution(List<String> argv, boolean served, Path cwd) {
        this.argv = List.copyOf(argv);
        this.served = served;
        this.cwd = cwd;
    }

    /** Sets how long a command waits for a busy state folder; null restores the default. */
    static void setLockWaitForTesting(Duration wait) {
        lockWait = wait == null ? StateLock.DEFAULT_WAIT : wait;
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
        Object command = leaf.commandSpec().userObject();
        if (!leaf.commandSpec().subcommands().isEmpty() || NOT_FORWARDED.contains(command.getClass())) {
            return new CommandLine.RunLast().execute(parseResult);
        }
        Path stateRoot = ClientStateRoot.get();
        if (served) {
            if (asksFirst(command)) {
                return refuseQuestion();
            }
            resolvePaths(parseResult, cwd);
            return new CommandLine.RunLast().execute(parseResult);
        }
        if (asksFirst(command) && OneWriter.agentRunning(stateRoot)) {
            return refuseQuestion();
        }
        List<String> forwarded = new ArrayList<>();
        forwarded.add(AgentControl.CWD_PREFIX + Path.of("").toAbsolutePath());
        forwarded.addAll(argv);
        try {
            OneWriter.Outcome outcome = OneWriter.run(stateRoot, forwarded, lockWait,
                    () -> new CommandLine.RunLast().execute(parseResult));
            return switch (outcome) {
                case OneWriter.Forwarded f -> {
                    System.out.print(f.response().getStdout());
                    System.err.print(f.response().getStderr());
                    System.out.flush();
                    System.err.flush();
                    yield f.response().getExitCode();
                }
                case OneWriter.RanDirect r -> r.exitCode();
                case OneWriter.NotAnswering n -> {
                    System.err.println(ErrorCode.STATE_LOCKED.in("error: " + n.message()));
                    yield 1;
                }
            };
        } catch (CommandLine.PicocliException e) {
            throw e;
        } catch (Exception e) {
            return NodeFileSyncCli.failed(e);
        }
    }

    /** True for a command that asks a question at the keyboard unless told not to; the agent cannot ask it. */
    private static boolean asksFirst(Object command) {
        return command instanceof FolderRemoveCommand remove && !remove.assumesYes();
    }

    private static int refuseQuestion() {
        System.err.println(ErrorCode.NEEDS_YES.in(
                "error: the agent is running and cannot ask; run the command again with --yes"));
        return 1;
    }

    /** Makes the relative paths of the command relative to the folder the command was typed in. */
    private static void resolvePaths(ParseResult parseResult, Path base) {
        if (base == null) {
            return;
        }
        for (ParseResult r = parseResult; r != null; r = r.hasSubcommand() ? r.subcommand() : null) {
            Object target = r.commandSpec().userObject();
            for (Field field : target.getClass().getDeclaredFields()) {
                if (field.getType() != Path.class || Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    if (field.get(target) instanceof Path value && !value.isAbsolute()) {
                        field.set(target, base.resolve(value).normalize());
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    // A field that cannot be read keeps its value.
                }
            }
        }
    }
}
