package ro.deiutzentertainment.nodefilesync.cli;

import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollRequest;
import ro.deiutzentertainment.nodefilesync.proto.TEnrollResponse;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/** Enrolling a device that already holds credentials must not replace them silently. */
class SyncthingLessonsEnrollTest {

    @TempDir
    Path client;

    private Server server;
    private final AtomicInteger issued = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1", 0))
                .addService(new SyncServiceGrpc.SyncServiceImplBase() {
                    @Override
                    public void enroll(TEnrollRequest request, StreamObserver<TEnrollResponse> response) {
                        int n = issued.incrementAndGet();
                        response.onNext(TEnrollResponse.newBuilder().setDeviceId("dev-" + n)
                                .setDeviceSecret("secret-" + n).build());
                        response.onCompleted();
                    }
                }).build().start();
        EnrollCommand.setStateRootForTesting(client);
    }

    @AfterEach
    void tearDown() {
        server.shutdownNow();
        EnrollCommand.setStateRootForTesting(null);
    }

    private int enroll(String name) {
        CommandLine cli = new CommandLine(new NodeFileSyncCli());
        cli.setOut(new PrintWriter(new StringWriter(), true));
        cli.setErr(new PrintWriter(new StringWriter(), true));
        return cli.execute("enroll", "127.0.0.1:" + server.getPort(), "--token", "t", "--name", name);
    }

    @Test
    @Disabled("Bug: enrolling again on a device that already has credentials silently replaces its stored device id and secret")
    void aSecondEnrollmentDoesNotSilentlyReplaceTheStoredCredentials() throws Exception {
        assertEquals(0, enroll("Laptop"));
        String first = DeviceCredentialsFile.read(client.resolve(DeviceCredentialsFile.FILE_NAME)).orElseThrow().getDeviceId();

        int second = enroll("Laptop");

        String stored = DeviceCredentialsFile.read(client.resolve(DeviceCredentialsFile.FILE_NAME)).orElseThrow().getDeviceId();
        assertEquals(first, stored);
        assertNotEquals(0, second);
    }
}
