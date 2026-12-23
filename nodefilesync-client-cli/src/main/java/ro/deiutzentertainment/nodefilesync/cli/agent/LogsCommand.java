package ro.deiutzentertainment.nodefilesync.cli.agent;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.util.List;
import java.util.concurrent.Callable;

/** {@code logs}: prints the latest lines of the activity log, including what was deleted and by which device. */
@Command(name = "logs", description = "Shows recent activity, including what was deleted and by which device.")
public final class LogsCommand implements Callable<Integer> {

    @Option(names = {"-n", "--lines"}, description = "How many lines to show (default ${DEFAULT-VALUE}).")
    int lines = 50;

    @Override
    public Integer call() {
        if (lines < 1) {
            System.err.println(ErrorCode.BAD_OPTION.in("logs: --lines must be at least 1"));
            return 1;
        }
        List<String> found = ActivityLog.forState(ClientStateRoot.get()).tail(lines);
        if (found.isEmpty()) {
            System.out.println("no activity logged yet");
            return 0;
        }
        found.forEach(System.out::println);
        return 0;
    }
}
