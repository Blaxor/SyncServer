package ro.deiutzentertainment.nodefilesync.cli.agent;

import picocli.CommandLine.Command;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.core.control.ControlClient;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

/** {@code stop}: asks the running agent to stop and waits until it has. */
@Command(name = "stop", description = "Stops the running agent.")
public final class StopCommand implements Callable<Integer> {

    private static final Duration WAIT = Duration.ofSeconds(30);

    @Override
    public Integer call() {
        Path stateRoot = ClientStateRoot.get();
        Optional<TControlResponse> reply;
        try {
            reply = ControlClient.send(OneWriter.socketPath(stateRoot), List.of(AgentControl.STOP));
        } catch (IOException e) {
            System.err.println(ErrorCode.AGENT_NOT_ANSWERING.in("stop: the agent did not answer: " + e.getMessage()));
            return 1;
        }
        if (reply.isEmpty()) {
            System.out.println("not running");
            return 0;
        }
        long end = System.nanoTime() + WAIT.toNanos();
        while (OneWriter.agentRunning(stateRoot)) {
            if (System.nanoTime() >= end) {
                System.err.println(ErrorCode.AGENT_DID_NOT_STOP.in(
                        "stop: the agent has not stopped after " + WAIT.toSeconds() + " seconds"));
                return 1;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 1;
            }
        }
        System.out.println("stopped");
        return 0;
    }
}
