package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.folder.CliTestSupport;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The {@code folder join}, {@code folder list --available} and {@code status} commands against a real local server. */
class ShareCommandsTest {

    @TempDir
    Path tmp;

    private TestSyncServer server;
    private FolderRegistry registry;
    private Path clientState;

    @BeforeEach
    void setUp() throws Exception {
        server = new TestSyncServer(tmp.resolve("server"));
        clientState = Files.createDirectories(tmp.resolve("client-state"));
        registry = CliTestSupport.registry(tmp);
        ClientStateRoot.setForTesting(clientState);
    }

    @AfterEach
    void tearDown() {
        server.close();
        ClientStateRoot.setForTesting(null);
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    private void enrollThisDevice() throws Exception {
        saveCredentials(server.enroll("laptop"));
    }

    private void saveCredentials(TDeviceCredentials credentials) throws Exception {
        DeviceCredentialsFile.write(clientState.resolve(DeviceCredentialsFile.FILE_NAME), credentials);
    }

    /** Another device puts a share with the given files on the server. */
    private String share(String name, String deviceName, String... fileAndContent) throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("other-" + UUID.randomUUID()));
        for (int i = 0; i < fileAndContent.length; i += 2) {
            Files.writeString(dir.resolve(fileAndContent[i]), fileAndContent[i + 1]);
        }
        String id = UUID.randomUUID().toString();
        ManagedChannel channel = server.channel();
        try {
            new FolderSync(channel, server.enroll(deviceName), tmp.resolve("state-" + id)).sync(
                    new FolderRecord(id, name, dir, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY),
                    (done, total) -> { });
        } finally {
            channel.shutdownNow();
        }
        return id;
    }

    @Test
    void availableSharesAreGroupedWithSizes() throws Exception {
        share("project/a", "d1", "f.txt", "12345");
        share("project/b", "d2", "f.txt", "123");
        share("Music", "d3", "s.txt", "1");
        enrollThisDevice();

        CliTestSupport.Result r = CliTestSupport.run("folder", "list", "--available");

        assertEquals(0, r.exitCode(), r.stderr());
        assertEquals(List.of("Music  1 B", "project/  8 B", "  a  5 B", "  b  3 B"), r.stdout().lines().toList());
    }

    @Test
    void availableWithNothingSharedSaysSo() throws Exception {
        enrollThisDevice();

        CliTestSupport.Result r = CliTestSupport.run("folder", "list", "--available");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("no folders"), r.stdout());
    }

    @Test
    void availableNeedsEnrollment() {
        CliTestSupport.Result r = CliTestSupport.run("folder", "list", "--available");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("not enrolled"), r.stderr());
    }

    @Test
    void availableSaysWhenTheServerIsUnreachable() throws Exception {
        int freePort;
        try (ServerSocket s = new ServerSocket(0)) {
            freePort = s.getLocalPort();
        }
        saveCredentials(server.enroll("laptop").toBuilder().setServerAddress("127.0.0.1:" + freePort).build());

        CliTestSupport.Result r = CliTestSupport.run("folder", "list", "--available");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("cannot reach the server at 127.0.0.1:" + freePort), r.stderr());
    }

    @Test
    void joinFillsAnEmptyFolderAndRegistersIt() throws Exception {
        share("project/a", "d1", "f.txt", "hello");
        enrollThisDevice();
        Path target = Files.createDirectories(tmp.resolve("laptop/a"));

        CliTestSupport.Result r = CliTestSupport.run("folder", "join", "project/a", target.toString());

        assertEquals(0, r.exitCode(), r.stderr());
        assertEquals("hello", Files.readString(target.resolve("f.txt")));
        assertTrue(r.stdout().contains("project/a: 100% (5 B of 5 B)"), r.stdout());
        assertTrue(r.stdout().contains("Joined folder 'project/a'"), r.stdout());
        assertEquals("project/a", registry.findAll().get(0).name());
    }

    @Test
    void joinedFolderSyncsBothWays() throws Exception {
        String id = share("project/a", "d1", "f.txt", "hello");
        enrollThisDevice();
        Path target = tmp.resolve("laptop/a");
        CliTestSupport.run("folder", "join", "project/a", target.toString());

        Files.writeString(target.resolve("mine.txt"), "from laptop");
        CliTestSupport.Result up = CliTestSupport.run("sync", "project/a");

        assertEquals(0, up.exitCode(), up.stderr());
        assertEquals("from laptop", Files.readString(server.files.resolve("project/a/mine.txt")));
        assertEquals(id, registry.findAll().get(0).id());
    }

    @Test
    void joinLeavesOutTheGivenExcludes() throws Exception {
        share("Docs", "d1", "keep.txt", "k", "skip.log", "s", "tmp.bak", "b");
        enrollThisDevice();
        Path patterns = Files.writeString(tmp.resolve("patterns.txt"), "*.bak\n\n");
        Path target = tmp.resolve("laptop/Docs");

        CliTestSupport.Result r = CliTestSupport.run("folder", "join", "Docs", target.toString(),
                "--exclude", "*.log", "--exclude-file", patterns.toString());

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(Files.exists(target.resolve("keep.txt")));
        assertFalse(Files.exists(target.resolve("skip.log")));
        assertFalse(Files.exists(target.resolve("tmp.bak")));
        assertEquals(List.of("*.log", "*.bak"), registry.findAll().get(0).excludes());
    }

    @Test
    void joinOfAnUnknownNameIsRefused() throws Exception {
        enrollThisDevice();

        CliTestSupport.Result r = CliTestSupport.run("folder", "join", "Nope", tmp.resolve("laptop/x").toString());

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no shared folder named 'Nope'"), r.stderr());
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void joinIntoAFolderWithFilesIsRefused() throws Exception {
        share("Docs", "d1", "a.txt", "a");
        enrollThisDevice();
        Path target = Files.createDirectories(tmp.resolve("laptop/Docs"));
        Files.writeString(target.resolve("mine.txt"), "x");

        CliTestSupport.Result r = CliTestSupport.run("folder", "join", "Docs", target.toString());

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("not empty"), r.stderr());
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void joinNeedsEnrollment() {
        CliTestSupport.Result r = CliTestSupport.run("folder", "join", "Docs", tmp.resolve("x").toString());

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("not enrolled"), r.stderr());
    }

    @Test
    void joiningTwiceUnderTheSameNameIsRefused() throws Exception {
        share("Docs", "d1", "a.txt", "a");
        enrollThisDevice();
        CliTestSupport.run("folder", "join", "Docs", tmp.resolve("laptop/one").toString());

        CliTestSupport.Result r = CliTestSupport.run("folder", "join", "docs", tmp.resolve("laptop/two").toString());

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("already has a folder named 'Docs'"), r.stderr());
    }

    @Test
    void aDeviceJoinedToOneShareGetsNoDataOfAnother() throws Exception {
        share("project/a", "d1", "a.txt", "alpha-content");
        share("project/b", "d2", "b.txt", "SECRET-OF-B");
        enrollThisDevice();
        Path target = tmp.resolve("laptop/a");

        assertEquals(0, CliTestSupport.run("folder", "join", "project/a", target.toString()).exitCode());
        assertEquals(0, CliTestSupport.run("sync").exitCode());

        try (Stream<Path> all = Files.walk(tmp.resolve("laptop")); Stream<Path> st = Files.walk(clientState)) {
            for (Path p : Stream.concat(all, st).filter(Files::isRegularFile).toList()) {
                assertFalse(new String(Files.readAllBytes(p), java.nio.charset.StandardCharsets.ISO_8859_1)
                        .contains("SECRET-OF-B"), p.toString());
            }
        }
        assertFalse(Files.exists(target.resolve("b.txt")));
        assertEquals(1, registry.findAll().size());
    }

    @Test
    void statusShowsTheClockInStepWithTheServer() throws Exception {
        enrollThisDevice();

        CliTestSupport.Result r = CliTestSupport.run("status");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("server: " + server.address()), r.stdout());
        assertTrue(r.stdout().contains("clock: in step with the server"), r.stdout());
        assertFalse(r.stdout().contains("warning"), r.stdout());
    }

    @Test
    void statusShowsAClockOffsetAndWarnsBeyondTheLimit() throws Exception {
        server.close();
        server = new TestSyncServer(tmp.resolve("server2"), Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-12)));
        enrollThisDevice();

        CliTestSupport.Result r = CliTestSupport.run("status");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().matches("(?s).*clock: 1[12]m \\d+s ahead of the server.*"), r.stdout());
        assertTrue(r.stdout().contains("ahead of the server"), r.stdout());
        assertTrue(r.stdout().contains("warning: this device's clock is more than 5 minutes off"), r.stdout());
    }

    @Test
    void syncFlagsAClockBeyondTheLimit() throws Exception {
        server.close();
        server = new TestSyncServer(tmp.resolve("server2"), Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-12)));
        enrollThisDevice();
        Path dir = Files.createDirectories(tmp.resolve("laptop/Docs"));
        Files.writeString(dir.resolve("a.txt"), "a");
        registry.add(new FolderRecord(UUID.randomUUID().toString(), "Docs", dir, List.of(), true,
                FolderRecord.DEFAULT_SEND_DELAY));

        CliTestSupport.Result r = CliTestSupport.run("sync", "Docs");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("Docs: warning: this device's clock is 1"), r.stdout());
    }

    @Test
    void statusSaysWhenTheServerIsUnreachable() throws Exception {
        int freePort;
        try (ServerSocket s = new ServerSocket(0)) {
            freePort = s.getLocalPort();
        }
        saveCredentials(server.enroll("laptop").toBuilder().setServerAddress("127.0.0.1:" + freePort).build());

        CliTestSupport.Result r = CliTestSupport.run("status");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("cannot reach the server at 127.0.0.1:" + freePort), r.stderr());
    }

    @Test
    void statusOfAFolderShowsTheScanAndTheClock() throws Exception {
        enrollThisDevice();
        Path dir = Files.createDirectories(tmp.resolve("laptop/Docs"));
        Files.writeString(dir.resolve("a.txt"), "a");
        CliTestSupport.run("folder", "add", dir.toString(), "--name", "Docs");

        CliTestSupport.Result r = CliTestSupport.run("status", "Docs");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("files: 1"), r.stdout());
        assertTrue(r.stdout().contains("clock: in step with the server"), r.stdout());
    }

    @Test
    void statusWithoutEnrollmentSaysSo() {
        CliTestSupport.Result r = CliTestSupport.run("status");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("not enrolled"), r.stdout());
    }
}
