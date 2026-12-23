package ro.deiutzentertainment.nodefilesync.core.control;

import lombok.extern.slf4j.Slf4j;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFolderException;
import ro.deiutzentertainment.nodefilesync.proto.TControlRequest;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Serves the local control channel: a Unix socket that only the owning user may open (mode
 * 0600). Each connection carries one length-delimited {@link TControlRequest} and gets one
 * {@link TControlResponse} back.
 */
@Slf4j
public final class ControlServer implements AutoCloseable {

    /** Longest socket path, in bytes, accepted on every supported system. */
    public static final int MAX_PATH_BYTES = 100;

    /** Runs one command received over the channel. */
    @FunctionalInterface
    public interface Handler {
        TControlResponse handle(List<String> args) throws Exception;
    }

    private final Path socket;
    private final ServerSocketChannel channel;
    private final Handler handler;
    private final AtomicInteger inFlight = new AtomicInteger();
    private volatile boolean closed;

    private ControlServer(Path socket, ServerSocketChannel channel, Handler handler) {
        this.socket = socket;
        this.channel = channel;
        this.handler = handler;
    }

    /** Binds the socket, replacing a file left by a process that stopped, and starts accepting. */
    public static ControlServer start(Path socket, Handler handler) throws IOException {
        int length = socket.toAbsolutePath().toString().getBytes(StandardCharsets.UTF_8).length;
        if (length > MAX_PATH_BYTES) {
            throw StateFolderException.pathTooLong("the control socket path is too long (" + length + " bytes, the limit is "
                    + MAX_PATH_BYTES + "): " + socket + ". Use a shorter state folder path.");
        }
        Files.deleteIfExists(socket);
        ServerSocketChannel channel = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            channel.bind(UnixDomainSocketAddress.of(socket));
            if (socket.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.setPosixFilePermissions(socket, PosixFilePermissions.fromString("rw-------"));
            }
        } catch (IOException | RuntimeException e) {
            channel.close();
            throw e;
        }
        ControlServer server = new ControlServer(socket, channel, handler);
        Thread.ofPlatform().daemon().name("control-channel").start(server::acceptLoop);
        return server;
    }

    public Path socket() {
        return socket;
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                SocketChannel connection = channel.accept();
                inFlight.incrementAndGet();
                Thread.ofVirtual().start(() -> serve(connection));
            } catch (ClosedChannelException e) {
                return;
            } catch (IOException e) {
                if (!closed) {
                    log.warn("control channel accept failed", e);
                }
            }
        }
    }

    private void serve(SocketChannel connection) {
        try {
            serveOne(connection);
        } finally {
            inFlight.decrementAndGet();
        }
    }

    private void serveOne(SocketChannel connection) {
        try (connection; InputStream in = Channels.newInputStream(connection);
             OutputStream out = Channels.newOutputStream(connection)) {
            TControlRequest request = TControlRequest.parseDelimitedFrom(in);
            if (request == null) {
                return;
            }
            TControlResponse response;
            try {
                response = handler.handle(request.getArgsList());
            } catch (Exception e) {
                log.warn("control command failed", e);
                response = TControlResponse.newBuilder().setExitCode(1)
                        .setStderr("command failed: " + e.getMessage() + "\n").build();
            }
            response.writeDelimitedTo(out);
            out.flush();
        } catch (IOException e) {
            log.warn("control channel connection failed", e);
        }
    }

    /** Longest wait, when closing, for commands still being answered to send their reply. */
    private static final long REPLY_GRACE_MILLIS = 2_000;

    /** Stops accepting, gives replies in progress a moment to be sent, and removes the socket file. */
    @Override
    public void close() throws IOException {
        closed = true;
        try {
            channel.close();
            long end = System.nanoTime() + REPLY_GRACE_MILLIS * 1_000_000;
            while (inFlight.get() > 0 && System.nanoTime() < end) {
                try {
                    Thread.sleep(10);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        } finally {
            Files.deleteIfExists(socket);
        }
    }
}
