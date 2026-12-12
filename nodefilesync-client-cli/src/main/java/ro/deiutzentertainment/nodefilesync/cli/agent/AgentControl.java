package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.cli.NodeFileSyncCli;
import ro.deiutzentertainment.nodefilesync.cli.ThreadOutput;
import ro.deiutzentertainment.nodefilesync.core.control.ControlServer;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Serves the agent's local control channel: commands typed in other processes arrive here and run inside the
 * agent, so the agent stays the one process working on the state folder.
 */
public final class AgentControl {

    /** The argument that tells the agent which folder a relative path in the command is relative to. */
    public static final String CWD_PREFIX = "--cwd=";

    /** The command that stops the agent. */
    public static final String STOP = "stop";

    private AgentControl() {
    }

    /** Starts answering on the state folder's control socket for this agent. */
    public static ControlServer start(Path stateRoot, SyncAgent agent) throws IOException {
        ThreadOutput.install();
        RunningAgent.set(agent);
        try {
            return ControlServer.start(OneWriter.socketPath(stateRoot), args -> handle(agent, args));
        } catch (IOException | RuntimeException e) {
            RunningAgent.clear();
            throw e;
        }
    }

    private static TControlResponse handle(SyncAgent agent, List<String> args) {
        if (args.equals(List.of(STOP))) {
            agent.requestStop();
            return TControlResponse.newBuilder().setStdout("stopping\n").build();
        }
        Path cwd = null;
        List<String> command = args;
        if (!args.isEmpty() && args.get(0).startsWith(CWD_PREFIX)) {
            cwd = Path.of(args.get(0).substring(CWD_PREFIX.length()));
            command = args.subList(1, args.size());
        }
        Path base = cwd;
        List<String> run = command;
        ThreadOutput.Captured result = ThreadOutput.capture(() -> NodeFileSyncCli.execute(run, true, base));
        return TControlResponse.newBuilder().setExitCode(result.exitCode()).setStdout(result.stdout())
                .setStderr(result.stderr()).build();
    }
}
