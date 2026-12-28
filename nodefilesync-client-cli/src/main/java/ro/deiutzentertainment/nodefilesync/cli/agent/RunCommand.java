package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;

import io.grpc.ManagedChannel;
import picocli.CommandLine.Command;
import ro.deiutzentertainment.nodefilesync.cli.ClientClock;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.ThreadOutput;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerServer;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.control.ControlServer;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.LockTimeoutException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code run}: runs the sync agent in the foreground. It owns this device's state folder until it stops, watches
 * every enabled folder and syncs changes without a command.
 */
@Command(name = "run", description = "Runs the sync agent: watches the folders and syncs changes without a command.")
public final class RunCommand implements Callable<Integer> {

    private static volatile Duration lockWait = StateLock.DEFAULT_WAIT;

    /** Sets how long {@code run} waits for a busy state folder; null restores the default. */
    public static void setLockWaitForTesting(Duration wait) {
        lockWait = wait == null ? StateLock.DEFAULT_WAIT : wait;
    }

    @Override
    public Integer call() {
        AgentSettings settings;
        int peerPort;
        try {
            peerPort = PeerServer.portFromEnvironment(System::getenv);
            settings = AgentSettings.fromEnvironment(System::getenv);
        } catch (IllegalArgumentException e) {
            System.err.println(ErrorCode.of(e, ErrorCode.BAD_SETTING).in("run: " + e.getMessage()));
            return 1;
        }
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "run: could not read this device's enrollment: " + e.getMessage()));
            return 1;
        }
        if (credentials.isEmpty()) {
            System.err.println(ErrorCode.NOT_ENROLLED.in(
                    "run: this device is not enrolled; run 'nodefilesync enroll' first"));
            return 1;
        }
        Path stateRoot = ClientStateRoot.get();
        if (OneWriter.agentRunning(stateRoot)) {
            System.err.println(ErrorCode.AGENT_ALREADY_RUNNING.in("run: an agent is already running for " + stateRoot));
            return 1;
        }
        try (StateLock lock = StateLock.acquire(stateRoot, lockWait)) {
            ManagedChannel channel = SyncRunner.open(credentials.get());
            ActivityLog log = ActivityLog.forState(stateRoot);
            PrintStream err = log.tee(System.err, ActivityLog.ERROR);
            PeerServer peers = new PeerServer(peerPort, channel, credentials.get(), ClientClock.get(), err);
            SyncAgent agent = new SyncAgent(FolderRegistryLocator.open(), stateRoot, channel, credentials.get(),
                    settings, log.tee(System.out, ActivityLog.INFO), err, peers);
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                agent.close();
                SyncRunner.close(channel);
            }, "agent-shutdown"));
            agent.start();
            ControlServer control = AgentControl.start(stateRoot, agent);
            log.write(ActivityLog.INFO, "agent started for " + credentials.get().getServerAddress());
            System.out.println("run: syncing folders of " + credentials.get().getServerAddress()
                    + "; press Ctrl+C or run 'nodefilesync stop' to stop");
            try {
                agent.awaitStop();
            } finally {
                control.close();
                RunningAgent.clear();
                ThreadOutput.uninstall();
                log.write(ActivityLog.INFO, "agent stopped");
            }
            SyncRunner.close(channel);
            return 0;
        } catch (LockTimeoutException e) {
            System.err.println(e.code().in("run: " + e.getMessage()));
            return 1;
        } catch (IOException e) {
            System.err.println(ErrorCode.of(e, ErrorCode.STATE_NOT_WRITABLE).in(
                    "run: could not take the state folder: " + e.getMessage()));
            return 1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 1;
        }
    }
}
