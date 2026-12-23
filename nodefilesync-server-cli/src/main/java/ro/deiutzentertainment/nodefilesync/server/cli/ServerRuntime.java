package ro.deiutzentertainment.nodefilesync.server.cli;

import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.control.ControlServer;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.LockTimeoutException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;
import ro.deiutzentertainment.nodefilesync.server.SyncServiceImpl;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * The running server: it owns the state folder (holds its lock), answers admin commands on the
 * control channel and serves devices over gRPC.
 */
final class ServerRuntime implements AutoCloseable {

    /** The server could not start; nothing was left running. */
    static final class StartException extends Exception implements CodedError {

        private final ErrorCode code;

        StartException(ErrorCode code, String message) {
            super(message);
            this.code = code;
        }

        @Override
        public ErrorCode code() {
            return code;
        }
    }

    private final StateLock lock;
    private final ServerServices services;
    private final ControlServer control;
    private final Server grpc;
    private boolean closed;

    private ServerRuntime(StateLock lock, ServerServices services, ControlServer control, Server grpc) {
        this.lock = lock;
        this.services = services;
        this.control = control;
        this.grpc = grpc;
    }

    static ServerRuntime start(Path stateDir, Path filesDir, InetSocketAddress listen, Duration lockWait)
            throws StartException, IOException {
        if (OneWriter.agentRunning(stateDir)) {
            throw new StartException(ErrorCode.SERVER_ALREADY_RUNNING,
                    "a NodeFileSync server is already running on " + stateDir);
        }
        StateLock lock;
        try {
            lock = StateLock.acquire(stateDir, lockWait);
        } catch (LockTimeoutException e) {
            throw new StartException(ErrorCode.STATE_LOCKED,
                    "the state folder " + stateDir + " is locked by another process: " + e.getMessage());
        }
        ServerServices services = null;
        ControlServer control = null;
        try {
            services = ServerServices.open(stateDir, filesDir, Clock.systemUTC());
            services.mover().recover();
            ServerServices served = services;
            control = ControlServer.start(OneWriter.socketPath(stateDir), args -> handle(served, args));
            ShareWatchers watchers = new ShareWatchers(services.state(), services.device(),
                    AgentSettings.fromEnvironment(System::getenv), FolderRecord.DEFAULT_SEND_DELAY, System.out,
                    System.err);
            services.watchers(watchers);
            Server grpc = startGrpc(listen, services);
            watchers.start();
            return new ServerRuntime(lock, services, control, grpc);
        } catch (IOException | RuntimeException | StartException e) {
            if (control != null) {
                control.close();
            }
            if (services != null) {
                services.close();
            }
            lock.close();
            throw e;
        }
    }

    /** Starts the gRPC server; starting only binds the address, so a failure here means it cannot be listened on. */
    private static Server startGrpc(InetSocketAddress listen, ServerServices services) throws StartException {
        try {
            return NettyServerBuilder.forAddress(listen)
                    .addService(SyncServiceImpl.withAuthentication(services.syncService(), services.registry()))
                    .build()
                    .start();
        } catch (IOException e) {
            throw new StartException(ErrorCode.CANNOT_LISTEN, "cannot listen on " + listen + ": " + e.getMessage());
        }
    }

    private static TControlResponse handle(ServerServices services, java.util.List<String> args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        var cl = NodeFileSyncServerCli.commandLine(services, args);
        cl.setOut(new PrintWriter(out, true));
        cl.setErr(new PrintWriter(err, true));
        int code = cl.execute(args.toArray(String[]::new));
        return TControlResponse.newBuilder().setExitCode(code).setStdout(out.toString()).setStderr(err.toString()).build();
    }

    int port() {
        return grpc.getPort();
    }

    void awaitTermination() throws InterruptedException {
        grpc.awaitTermination();
    }

    /** Stops serving and releases the state folder. */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        services.watchers().close();
        grpc.shutdown();
        try {
            if (!grpc.awaitTermination(5, TimeUnit.SECONDS)) {
                grpc.shutdownNow();
            }
        } catch (InterruptedException e) {
            grpc.shutdownNow();
            Thread.currentThread().interrupt();
        }
        try {
            control.close();
        } catch (IOException ignored) {
            // The socket file is replaced on the next start.
        }
        services.close();
        try {
            lock.close();
        } catch (IOException ignored) {
            // The lock is released when the process ends.
        }
    }
}
