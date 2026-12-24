package ro.deiutzentertainment.nodefilesync.cli;

import io.grpc.Server;
import io.grpc.Status;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import ro.deiutzentertainment.nodefilesync.cli.folder.CliTestSupport;
import ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.RemoteError;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnrollCommandTest {

    @TempDir
    Path client;

    private Server server;

    /** Accepts the token "good" and refuses anything else. */
    private static final class FakeService extends SyncServiceGrpc.SyncServiceImplBase {
        @Override
        public void enroll(TEnrollRequest request, StreamObserver<TEnrollResponse> response) {
            if (request.getRequestedName().equals("Taken")) {
                response.onError(RemoteError.of(Status.ALREADY_EXISTS, ErrorCode.DEVICE_NAME_TAKEN, "pick another name"));
                return;
            }
            if (request.getRequestedName().equals("Silent")) {
                response.onError(Status.INTERNAL.asRuntimeException());
                return;
            }
            if (!request.getEnrollmentToken().equals("good")) {
                response.onError(Status.PERMISSION_DENIED.withDescription("the token is not valid").asRuntimeException());
                return;
            }
            response.onNext(TEnrollResponse.newBuilder().setDeviceId("dev-1").setDeviceSecret("s3cret").build());
            response.onCompleted();
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .addService(new FakeService()).build().start();
        EnrollCommand.setStateRootForTesting(client);
    }

    @AfterEach
    void tearDown() {
        server.shutdownNow();
        EnrollCommand.setStateRootForTesting(null);
    }

    private record Result(int exitCode, String stdout, String stderr) {
    }

    private static Result enroll(String... args) {
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        CommandLine cli = new CommandLine(new NodeFileSyncCli());
        cli.setOut(new PrintWriter(out, true));
        cli.setErr(new PrintWriter(err, true));
        String[] argv = new String[args.length + 1];
        argv[0] = "enroll";
        System.arraycopy(args, 0, argv, 1, args.length);
        return new Result(cli.execute(argv), out.toString(), err.toString());
    }

    private Path credentials() {
        return client.resolve(DeviceCredentialsFile.FILE_NAME);
    }

    @Test
    void enrollingStoresTheCredentialsReadableByTheOwnerOnly() throws Exception {
        String address = "127.0.0.1:" + server.getPort();
        Result r = enroll(address, "--token", "good", "--name", "Laptop");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("enrolled as Laptop"), r.stdout());
        TDeviceCredentials stored = DeviceCredentialsFile.read(credentials()).orElseThrow();
        assertEquals("dev-1", stored.getDeviceId());
        assertEquals("s3cret", stored.getDeviceSecret());
        assertEquals(address, stored.getServerAddress());
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(credentials())));
    }

    @Test
    void aRefusedEnrollmentStoresNothing() {
        Result r = enroll("127.0.0.1:" + server.getPort(), "--token", "bad", "--name", "Laptop");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("enrollment refused: the token is not valid"), r.stderr());
        assertTrue(Files.notExists(credentials()));
    }

    @Test
    void anUnreachableServerIsReported() throws Exception {
        int freePort;
        try (ServerSocket s = new ServerSocket(0)) {
            freePort = s.getLocalPort();
        }
        Result r = enroll("127.0.0.1:" + freePort, "--token", "good", "--name", "Laptop");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("cannot reach the server"), r.stderr());
        assertTrue(Files.notExists(credentials()));
    }

    @Test
    void aServerAddressWithoutAPortIsRejected() {
        Result r = enroll("myserver", "--token", "good", "--name", "Laptop");

        assertEquals(2, r.exitCode());
        assertTrue(r.stderr().contains("<host:port>"), r.stderr());
    }

    @Test
    void aRefusedTokenIsShownWithItsCode() {
        Result r = enroll("127.0.0.1:" + server.getPort(), "--token", "bad", "--name", "Laptop");

        assertTrue(r.stderr().contains("the token is not valid [SETUP-105]"), r.stderr());
    }

    @Test
    void anUnreachableServerIsShownWithItsCode() throws Exception {
        int freePort;
        try (ServerSocket s = new ServerSocket(0)) {
            freePort = s.getLocalPort();
        }
        Result r = enroll("127.0.0.1:" + freePort, "--token", "good", "--name", "Laptop");

        assertTrue(r.stderr().stripTrailing().endsWith("[SYNC-201]"), r.stderr());
    }

    @Test
    void theCodeTheServerSendsIsShownWhenEnrollmentIsRefused() {
        Result r = enroll("127.0.0.1:" + server.getPort(), "--token", "good", "--name", "Taken");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("pick another name [" + ErrorCode.DEVICE_NAME_TAKEN.id() + "]"), r.stderr());
    }

    @Test
    void aRefusedEnrollmentWithoutAReasonShowsTheMeaningOfItsCode() {
        Result r = enroll("127.0.0.1:" + server.getPort(), "--token", "good", "--name", "Silent");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains(ErrorCode.SERVER_ERROR.in(ErrorCode.SERVER_ERROR.meaning())), r.stderr());
    }

    @Test
    void wrongArgumentsAreShownWithTheirCodeAndTheUsage() {
        CliTestSupport.Result r = CliTestSupport.run("enroll", "host:1");

        assertEquals(2, r.exitCode());
        assertTrue(r.stderr().contains("[SETUP-113]"), r.stderr());
        assertTrue(r.stderr().contains("Usage:"), r.stderr());
    }

    @Test
    void aStateFolderThatCannotBeUsedIsShownWithItsCode() throws Exception {
        Path file = Files.writeString(client.resolve("a-file"), "x");
        EnrollCommand.setStateRootForTesting(file);

        CliTestSupport.Result r = CliTestSupport.run(
                "enroll", "127.0.0.1:" + server.getPort(), "--token", "good", "--name", "Laptop");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("[SETUP-110]"), r.stderr());
    }
}
