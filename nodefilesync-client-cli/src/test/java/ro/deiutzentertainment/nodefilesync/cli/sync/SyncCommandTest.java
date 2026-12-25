package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.folder.CliTestSupport;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncCommandTest {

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

    private void enroll() throws Exception {
        saveCredentials(server.enroll("pc"));
    }

    private void saveCredentials(TDeviceCredentials credentials) throws Exception {
        DeviceCredentialsFile.write(clientState.resolve(DeviceCredentialsFile.FILE_NAME), credentials);
    }

    private Path addFolder(String name, byte[] content) throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("pc").resolve(name));
        Files.write(dir.resolve("data.bin"), content);
        registry.add(new FolderRecord(java.util.UUID.randomUUID().toString(), name, dir, List.of(), true,
                FolderRecord.DEFAULT_SEND_DELAY));
        return dir;
    }

    private static byte[] randomBytes(int size) {
        byte[] b = new byte[size];
        new Random(7).nextBytes(b);
        return b;
    }

    @Test
    void syncsOneFolderAndPrintsProgress() throws Exception {
        enroll();
        byte[] content = randomBytes(3 * 1024 * 1024);
        addFolder("Saves", content);

        CliTestSupport.Result r = CliTestSupport.run("sync", "Saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertArrayEquals(content, Files.readAllBytes(server.files.resolve("Saves/data.bin")));
        assertTrue(r.stdout().contains("Saves: 0% (0 B of 3.0 MiB)"), r.stdout());
        assertTrue(r.stdout().contains("Saves: 100% (3.0 MiB of 3.0 MiB)"), r.stdout());
        assertTrue(r.stdout().contains("Saves: sent 1 entries, server version "), r.stdout());
    }

    @Test
    void withoutANameSyncsEveryFolder() throws Exception {
        enroll();
        addFolder("Saves", new byte[]{1, 2, 3});
        addFolder("Mods", new byte[]{4, 5});

        CliTestSupport.Result r = CliTestSupport.run("sync");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(Files.exists(server.files.resolve("Saves/data.bin")));
        assertTrue(Files.exists(server.files.resolve("Mods/data.bin")));
    }

    @Test
    void secondSyncReportsNothingToSend() throws Exception {
        enroll();
        addFolder("Saves", new byte[]{1});
        CliTestSupport.run("sync", "Saves");

        CliTestSupport.Result r = CliTestSupport.run("sync", "Saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("Saves: up to date"), r.stdout());
    }

    @Test
    void tellsThatLeftoverDownloadsWereRemoved() throws Exception {
        enroll();
        addFolder("Saves", new byte[]{1});
        Path left = new StateDirectory(clientState).folderDir(registry.findAll().getFirst().id())
                .resolve("tmp/files/old/chunk-ab");
        Files.createDirectories(left.getParent());
        Files.write(left, new byte[5]);

        CliTestSupport.Result r = CliTestSupport.run("sync", "Saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertFalse(Files.exists(left));
        assertTrue(r.stdout().contains("Saves: removed 1 leftover download files (5 B)"), r.stdout());
    }

    @Test
    void unknownFolderName() throws Exception {
        enroll();

        CliTestSupport.Result r = CliTestSupport.run("sync", "Nope");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no folder named 'Nope'"), r.stderr());
    }

    @Test
    void notEnrolled() throws Exception {
        addFolder("Saves", new byte[]{1});

        CliTestSupport.Result r = CliTestSupport.run("sync", "Saves");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("this device is not enrolled"), r.stderr());
    }

    @Test
    void unreachableServer() throws Exception {
        int freePort;
        try (ServerSocket s = new ServerSocket(0)) {
            freePort = s.getLocalPort();
        }
        TDeviceCredentials real = server.enroll("pc");
        saveCredentials(real.toBuilder().setServerAddress("127.0.0.1:" + freePort).build());
        addFolder("Saves", new byte[]{1});

        CliTestSupport.Result r = CliTestSupport.run("sync", "Saves");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("cannot reach the server at 127.0.0.1:" + freePort), r.stderr());
    }

    @Test
    void fullServerDiskSaysSoAndTheNextSyncFinishes() throws Exception {
        enroll();
        addFolder("Saves", randomBytes(10_000));
        server.freeBytes.set(0);

        CliTestSupport.Result full = CliTestSupport.run("sync", "Saves");

        assertEquals(1, full.exitCode());
        assertTrue(full.stderr().contains("the server disk is full"), full.stderr());
        assertFalse(Files.exists(server.files.resolve("Saves/data.bin")));

        server.freeBytes.set(Long.MAX_VALUE);
        assertEquals(0, CliTestSupport.run("sync", "Saves").exitCode());
        assertTrue(Files.exists(server.files.resolve("Saves/data.bin")));
    }

    @Test
    void refusedNamesAreReported() throws Exception {
        enroll();
        Path dir = addFolder("Saves", new byte[]{1});
        Files.writeString(dir.resolve("bad:name.txt"), "x");

        CliTestSupport.Result r = CliTestSupport.run("sync", "Saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("not sent: bad:name.txt"), r.stdout());
    }

    @Test
    void folderAddUploadsWhenEnrolled() throws Exception {
        enroll();
        Path dir = Files.createDirectories(tmp.resolve("pc/New"));
        Files.writeString(dir.resolve("a.txt"), "hi");

        CliTestSupport.Result r = CliTestSupport.run("folder", "add", dir.toString(), "--name", "New");

        assertEquals(0, r.exitCode(), r.stderr());
        assertEquals("hi", Files.readString(server.files.resolve("New/a.txt")));
    }

    @Test
    void entriesFromAnotherDeviceAreReceivedAndReported() throws Exception {
        enroll();
        Path dir = addFolder("Saves", new byte[]{1});
        FolderRecord folder = registry.findAll().get(0);
        CliTestSupport.run("sync", "Saves");
        Path other = Files.createDirectories(tmp.resolve("laptop/Saves"));
        Files.writeString(other.resolve("from-laptop.txt"), "hi");
        io.grpc.ManagedChannel channel = server.channel();
        try {
            new FolderSync(channel, server.enroll("laptop"), tmp.resolve("laptop-state")).sync(
                    new FolderRecord(folder.id(), "Saves", other, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY),
                    (done, total) -> { });
        } finally {
            channel.shutdownNow();
        }

        CliTestSupport.Result r = CliTestSupport.run("sync", "Saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("Saves: received 1 entries"), r.stdout());
        assertEquals("hi", Files.readString(dir.resolve("from-laptop.txt")));
    }

    @Test
    void folderAddWithoutEnrollmentOnlyRegisters() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("pc/New"));
        Files.writeString(dir.resolve("a.txt"), "hi");

        CliTestSupport.Result r = CliTestSupport.run("folder", "add", dir.toString(), "--name", "New");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("not enrolled"), r.stdout());
        assertEquals(1, registry.findAll().size());
    }
}
