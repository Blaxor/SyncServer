package ro.deiutzentertainment.nodefilesync.core.control;

import ro.deiutzentertainment.nodefilesync.proto.TControlRequest;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Sends one command to the process serving a control socket. */
public final class ControlClient {

    private ControlClient() {
    }

    /**
     * @return the reply, or empty if nothing is listening on the socket
     * @throws IOException if the connection was made but broke before a reply arrived
     */
    public static Optional<TControlResponse> send(Path socket, List<String> args) throws IOException {
        Optional<SocketChannel> connected = connect(socket);
        if (connected.isEmpty()) {
            return Optional.empty();
        }
        try (SocketChannel connection = connected.get();
             InputStream in = Channels.newInputStream(connection);
             OutputStream out = Channels.newOutputStream(connection)) {
            TControlRequest.newBuilder().addAllArgs(args).build().writeDelimitedTo(out);
            out.flush();
            TControlResponse response = TControlResponse.parseDelimitedFrom(in);
            if (response == null) {
                throw new IOException("the control channel closed before replying: " + socket);
            }
            return Optional.of(response);
        }
    }

    /** Whether a process is listening on the socket. */
    public static boolean answers(Path socket) {
        Optional<SocketChannel> connected = connect(socket);
        connected.ifPresent(c -> {
            try {
                c.close();
            } catch (IOException ignored) {
                // Only the connection attempt matters here.
            }
        });
        return connected.isPresent();
    }

    private static Optional<SocketChannel> connect(Path socket) {
        if (!Files.exists(socket)) {
            return Optional.empty();
        }
        try {
            SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
            try {
                channel.connect(UnixDomainSocketAddress.of(socket));
                return Optional.of(channel);
            } catch (IOException e) {
                channel.close();
                return Optional.empty();
            }
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
