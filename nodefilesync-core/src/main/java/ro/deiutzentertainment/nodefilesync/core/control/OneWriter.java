package ro.deiutzentertainment.nodefilesync.core.control;

import ro.deiutzentertainment.nodefilesync.core.datastorage.LockTimeoutException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Runs a command against a state folder that one process owns at a time. If the owner answers
 * on the control channel the command is sent to it; if the state is free the command runs
 * directly under the state lock; a lock held by something that does not answer is waited for
 * up to the given time, then the command fails without changing anything.
 */
public final class OneWriter {

    public static final String SOCKET_NAME = "control.sock";

    private static final long POLL_MILLIS = 50;

    /** A command that works on the state directly; called with the state lock held. */
    @FunctionalInterface
    public interface Direct {
        int run() throws Exception;
    }

    public sealed interface Outcome permits Forwarded, RanDirect, NotAnswering {
    }

    /** The running owner ran the command and sent this reply. */
    public record Forwarded(TControlResponse response) implements Outcome {
    }

    /** No owner was running; the command ran here and returned this exit code. */
    public record RanDirect(int exitCode) implements Outcome {
    }

    /** The lock stayed held and nothing answered on the channel; nothing ran. */
    public record NotAnswering(String message) implements Outcome {
    }

    private OneWriter() {
    }

    public static Path socketPath(Path stateRoot) {
        return stateRoot.resolve(SOCKET_NAME);
    }

    /** Whether a process owning this state folder answers on its control channel. */
    public static boolean agentRunning(Path stateRoot) {
        return ControlClient.answers(socketPath(stateRoot));
    }

    public static Outcome run(Path stateRoot, List<String> args, Duration maxWait, Direct direct) throws Exception {
        long deadline = System.nanoTime() + maxWait.toNanos();
        Path socket = socketPath(stateRoot);
        while (true) {
            Optional<TControlResponse> reply = ControlClient.send(socket, args);
            if (reply.isPresent()) {
                return new Forwarded(reply.get());
            }
            StateLock lock = tryLock(stateRoot);
            if (lock != null) {
                try (lock) {
                    return new RanDirect(direct.run());
                }
            }
            if (System.nanoTime() >= deadline) {
                return new NotAnswering("the state folder " + stateRoot + " is locked by another process and its"
                        + " control channel does not answer (waited " + maxWait.toSeconds() + "s); nothing was changed");
            }
            try {
                Thread.sleep(POLL_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted while waiting for the state folder", e);
            }
        }
    }

    private static StateLock tryLock(Path stateRoot) throws IOException {
        try {
            return StateLock.acquire(stateRoot, Duration.ZERO);
        } catch (LockTimeoutException e) {
            return null;
        }
    }
}
