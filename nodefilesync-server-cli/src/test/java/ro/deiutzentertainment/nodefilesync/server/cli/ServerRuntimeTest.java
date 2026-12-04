package ro.deiutzentertainment.nodefilesync.server.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import ro.deiutzentertainment.nodefilesync.cli.EnrollCommand;
import ro.deiutzentertainment.nodefilesync.cli.NodeFileSyncCli;
import ro.deiutzentertainment.nodefilesync.core.control.OneWriter;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.admin;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.field;

/** A running server answers admin commands over the control channel and enrolls devices over gRPC. */
class ServerRuntimeTest {

    @TempDir
    Path tmp;

    private Path state;
    private Path files;
    private ServerRuntime runtime;

    @BeforeEach
    void setUp() throws Exception {
        state = Files.createDirectories(tmp.resolve("state"));
        files = Files.createDirectories(tmp.resolve("files"));
        AdminExecution.lockWait = Duration.ofMillis(300);
        runtime = ServerRuntime.start(state, files, new InetSocketAddress("127.0.0.1", 0), Duration.ofSeconds(1));
    }

    @AfterEach
    void tearDown() {
        runtime.close();
        AdminExecution.lockWait = StateLock.DEFAULT_WAIT;
        EnrollCommand.setStateRootForTesting(null);
    }

    @Test
    void aTokenCreatedThroughTheChannelEnrollsADevice() throws Exception {
        AdminTestSupport.Result created = admin(state, files, "admin", "token", "create");
        assertEquals(0, created.exitCode(), created.stderr());
        String token = field(created.stdout(), "token");

        Path client = Files.createDirectories(tmp.resolve("client"));
        EnrollCommand.setStateRootForTesting(client);
        StringWriter out = new StringWriter();
        StringWriter err = new StringWriter();
        CommandLine cli = new CommandLine(new NodeFileSyncCli());
        cli.setOut(new PrintWriter(out, true));
        cli.setErr(new PrintWriter(err, true));
        int code = cli.execute("enroll", "127.0.0.1:" + runtime.port(), "--token", token, "--name", "Laptop");

        assertEquals(0, code, err.toString());
        assertTrue(out.toString().contains("enrolled as Laptop"), out.toString());
        assertTrue(DeviceCredentialsFile.read(client.resolve(DeviceCredentialsFile.FILE_NAME)).isPresent());
        assertTrue(admin(state, files, "admin", "device", "list").stdout().contains("Laptop"));
    }

    @Test
    void aSecondStartOnTheSameStateIsRefused() {
        ServerRuntime.StartException e = assertThrows(ServerRuntime.StartException.class,
                () -> ServerRuntime.start(state, files, new InetSocketAddress("127.0.0.1", 0), Duration.ofMillis(200)));
        assertTrue(e.getMessage().contains("already running"), e.getMessage());
    }

    @Test
    void startForwardedToARunningServerIsRefused() {
        AdminTestSupport.Result r = admin(state, files, "admin", "start", "--listen", "127.0.0.1:0");
        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("already running"), r.stderr());
    }

    @Test
    void closingReleasesTheStateFolder() throws Exception {
        runtime.close();
        assertFalse(Files.exists(OneWriter.socketPath(state)));
        try (StateLock ignored = StateLock.acquire(state, Duration.ZERO)) {
            assertTrue(Files.exists(state));
        }
        assertEquals("no open tokens", admin(state, files, "admin", "token", "list").stdout().trim());
    }
}
