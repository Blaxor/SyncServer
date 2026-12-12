package ro.deiutzentertainment.nodefilesync.cli.sync;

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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code status --deleted}: the deletion notes still waiting and the devices they wait for. */
class StatusDeletedTest {

    private static final String ID = "6a1f0c34-5b7e-4d2a-9c11-0e4b7d2f8a90";

    @TempDir
    Path tmp;

    private TestSyncServer server;
    private Path clientState;
    private FolderRegistry registry;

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

    private FolderSync device(String name, Path dir) throws Exception {
        TDeviceCredentials credentials = server.enroll(name);
        return new FolderSync(server.channel(), credentials, tmp.resolve(name + "-state"), Clock.systemUTC(),
                p -> Long.MAX_VALUE);
    }

    private FolderRecord record(String name, Path dir) {
        return new FolderRecord(ID, name, dir, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY);
    }

    /** The pc deleted a file that the laptop has not applied yet; returns the pc's folder name as registered. */
    private void deletionWaitingForLaptop() throws Exception {
        Path pcDir = Files.createDirectories(tmp.resolve("pc/Docs"));
        Path laptopDir = Files.createDirectories(tmp.resolve("laptop/Docs"));
        Files.writeString(pcDir.resolve(".nodefilesync-folder-id"), ID);
        Files.writeString(pcDir.resolve("a.txt"), "v1");
        FolderSync pc = device("pc", pcDir);
        FolderSync laptop = device("laptop", laptopDir);
        pc.sync(record("Docs", pcDir), (d, t) -> { });
        laptop.sync(record("Docs", laptopDir), (d, t) -> { });
        Files.delete(pcDir.resolve("a.txt"));
        pc.sync(record("Docs", pcDir), (d, t) -> { });
        registry.add(record("Docs", pcDir));
        DeviceCredentialsFile.write(clientState.resolve(DeviceCredentialsFile.FILE_NAME), server.enroll("cli"));
    }

    @Test
    void listsTheDevicesANoteIsWaitingFor() throws Exception {
        deletionWaitingForLaptop();

        CliTestSupport.Result r = CliTestSupport.run("status", "--deleted");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("share: Docs"), r.stdout());
        assertTrue(r.stdout().contains("waiting for laptop: 1 deletion"), r.stdout());
    }

    @Test
    void saysSoWhenNoNoteIsWaiting() throws Exception {
        DeviceCredentialsFile.write(clientState.resolve(DeviceCredentialsFile.FILE_NAME), server.enroll("cli"));

        CliTestSupport.Result r = CliTestSupport.run("status", "--deleted");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("no deletion notes waiting"), r.stdout());
    }

    @Test
    void aFolderNameLimitsTheListToThatShare() throws Exception {
        deletionWaitingForLaptop();
        Path other = Files.createDirectories(tmp.resolve("pc/Other"));
        registry.add(new FolderRecord("11111111-2222-4333-8444-555555555555", "Other", other, List.of(), true,
                FolderRecord.DEFAULT_SEND_DELAY));

        CliTestSupport.Result r = CliTestSupport.run("status", "--deleted", "Other");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("no deletion notes waiting"), r.stdout());
    }

    @Test
    void anUnknownFolderNameFails() throws Exception {
        deletionWaitingForLaptop();

        CliTestSupport.Result r = CliTestSupport.run("status", "--deleted", "Nope");

        assertEquals(1, r.exitCode());
    }

    @Test
    void aDeviceThatIsNotEnrolledIsToldSo() throws IOException {
        CliTestSupport.Result r = CliTestSupport.run("status", "--deleted");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("not enrolled"), r.stdout());
    }
}
