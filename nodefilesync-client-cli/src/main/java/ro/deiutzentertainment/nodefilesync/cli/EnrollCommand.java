package ro.deiutzentertainment.nodefilesync.cli;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.core.datastorage.LockTimeoutException;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/** {@code nodefilesync enroll <host:port> --token <token> --name <name>}: registers this device with the server. */
@Command(name = "enroll", description = "Register this device with the server using a one-time token")
public final class EnrollCommand implements Callable<Integer> {

    private static final long DEADLINE_SECONDS = 30;

    @Parameters(paramLabel = "<host:port>", description = "the server's Tailscale address and port")
    String server;

    @Option(names = "--token", required = true, paramLabel = "<token>",
            description = "the token from 'nodefilesync admin token create' on the server")
    String token;

    @Option(names = "--name", required = true, paramLabel = "<name>", description = "a name for this device")
    String name;

    @Option(names = "--yes", description = "confirm replacing the stored credentials of an already enrolled device")
    boolean yes;

    @Spec
    CommandSpec spec;

    /** Points the command at this client state folder instead of the per-OS default. */
    public static void setStateRootForTesting(Path root) {
        ClientStateRoot.setForTesting(root);
    }

    @Override
    public Integer call() throws IOException {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        int colon = server.lastIndexOf(':');
        if (colon <= 0 || colon == server.length() - 1 || !server.substring(colon + 1).chars().allMatch(Character::isDigit)) {
            err.println(ErrorCode.BAD_ADDRESS.in("error: expected the server as <host:port>, got '" + server + "'"));
            return 2;
        }
        Path root = ClientStateRoot.get();
        if (OneWriter.agentRunning(root)) {
            err.println(ErrorCode.AGENT_ALREADY_RUNNING.in(
                    "error: an agent is running for " + root + "; run 'nodefilesync stop' first"));
            return 1;
        }
        try (StateLock ignored = StateLock.acquire(root)) {
            Path file = root.resolve(DeviceCredentialsFile.FILE_NAME);
            boolean enrolled;
            try {
                enrolled = DeviceCredentialsFile.read(file).isPresent();
            } catch (IOException e) {
                err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                        "error: could not read this device's enrollment: " + e.getMessage()));
                return 1;
            }
            if (enrolled && !yes) {
                err.println(ErrorCode.ALREADY_ENROLLED.in(
                        "error: this device is already enrolled; nothing was changed. Enrolling again replaces its"
                        + " stored credentials; add --yes to confirm"));
                return 1;
            }
            TEnrollResponse reply;
            ManagedChannel channel = NettyChannelBuilder.forTarget(server).usePlaintext().build();
            try {
                reply = SyncServiceGrpc.newBlockingStub(channel)
                        .withDeadlineAfter(DEADLINE_SECONDS, TimeUnit.SECONDS)
                        .enroll(TEnrollRequest.newBuilder()
                                .setEnrollmentToken(token)
                                .setRequestedName(name)
                                .setProtocolVersion(ProtocolVersion.CURRENT)
                                .build());
            } catch (StatusRuntimeException e) {
                ErrorCode code = SyncRunner.code(e);
                if (code == ErrorCode.DEVICE_REFUSED) {
                    code = ErrorCode.TOKEN_REFUSED; // a device that enrolls has no identity yet, only the token
                }
                if (code == ErrorCode.SERVER_UNREACHABLE) {
                    err.println(code.in("error: cannot reach the server at " + server
                            + ". Check that it runs and that this device is on your Tailscale network."));
                } else {
                    String reason = e.getStatus().getDescription();
                    err.println(code.in("error: enrollment refused: " + (reason == null ? code.meaning() : reason)));
                }
                return 1;
            } finally {
                channel.shutdownNow();
            }
            try {
                DeviceCredentialsFile.write(file, TDeviceCredentials.newBuilder()
                        .setServerAddress(server)
                        .setDeviceId(reply.getDeviceId())
                        .setDeviceSecret(reply.getDeviceSecret())
                        .build());
            } catch (IOException e) {
                err.println(ErrorCode.STATE_NOT_WRITABLE.in(
                        "error: could not store this device's enrollment: " + e.getMessage()));
                return 1;
            }
            out.println("enrolled as " + name + " (device id " + reply.getDeviceId() + ")");
            return 0;
        } catch (LockTimeoutException e) {
            err.println(e.code().in("error: " + e.getMessage()));
            return 1;
        }
    }
}
