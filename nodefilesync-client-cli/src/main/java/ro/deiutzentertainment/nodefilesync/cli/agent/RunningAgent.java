package ro.deiutzentertainment.nodefilesync.cli.agent;

import java.util.Optional;

/** The agent that runs in this process, if any; commands that the agent runs for others read its state here. */
public final class RunningAgent {

    private static volatile SyncAgent current;

    private RunningAgent() {
    }

    public static void set(SyncAgent agent) {
        current = agent;
    }

    public static void clear() {
        current = null;
    }

    public static Optional<SyncAgent> get() {
        return Optional.ofNullable(current);
    }
}
