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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The {@code folder remove} command, and what {@code sync}, {@code status} and {@code folder list} show around it. */
class FolderRemoveCommandTest {

    private static final String ID = "6a1f0c34-5b7e-4d2a-9c11-0e4b7d2f8a90";

    @TempDir
    Path tmp;

    private TestSyncServer server;
    private FolderRegistry registry;
    private Path dir;

    @BeforeEach
    void setUp() throws Exception {
        server = new TestSyncServer(tmp.resolve("server"));
        Path clientState = Files.createDirectories(tmp.resolve("client-state"));
        registry = CliTestSupport.registry(tmp);
        ClientStateRoot.setForTesting(clientState);
        DeviceCredentialsFile.write(clientState.resolve(DeviceCredentialsFile.FILE_NAME), server.enroll("cli"));
        dir = Files.createDirectories(tmp.resolve("Docs"));
        registry.add(new FolderRecord(ID, "Docs", dir, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY));
        Files.writeString(dir.resolve("a.txt"), "alpha");
        Files.setLastModifiedTime(dir.resolve("a.txt"),
                java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() - 60_000));
        assertEquals(0, CliTestSupport.run("sync").exitCode());
    }

    @AfterEach
    void tearDown() {
        server.close();
        ClientStateRoot.setForTesting(null);
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void removeWithYesDeletesTheCopyAndLeavesTheServerAlone() throws Exception {
        CliTestSupport.Result r = CliTestSupport.run("folder", "remove", "Docs", "--yes");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("Removed folder 'Docs'"), r.stdout());
        assertFalse(Files.exists(dir));
        assertTrue(registry.findAll().isEmpty());
        assertEquals("alpha", Files.readString(server.files.resolve("Docs").resolve("a.txt")));
    }

    @Test
    void removeOfAnUnknownFolderFails() {
        CliTestSupport.Result r = CliTestSupport.run("folder", "remove", "Nope", "--yes");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no folder named 'Nope'"), r.stderr());
    }

    @Test
    void keepFilesKeepsTheFilesAndSaysSo() throws Exception {
        CliTestSupport.Result r = CliTestSupport.run("folder", "remove", "Docs", "--yes", "--keep-files");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("its files are kept at"), r.stdout());
        assertEquals("alpha", Files.readString(dir.resolve("a.txt")));
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void aPartialRemovalIsListedByStatusAndFolderList() throws Exception {
        Files.writeString(dir.resolve("new.txt"), "fresh");

        CliTestSupport.Result removed = CliTestSupport.run("folder", "remove", "Docs", "--yes", "--force");
        CliTestSupport.Result status = CliTestSupport.run("status");
        CliTestSupport.Result list = CliTestSupport.run("folder", "list");

        assertEquals(0, removed.exitCode(), removed.stderr());
        assertTrue(status.stdout().contains("removal: Docs: partial, 1 kept files"), status.stdout());
        assertTrue(status.stdout().contains("kept: new.txt"), status.stdout());
        assertTrue(list.stdout().contains("\tpartial\t"), list.stdout());
    }

    @Test
    void syncRefusesAFolderThatIsBeingRemoved() throws Exception {
        Files.writeString(dir.resolve("new.txt"), "fresh");
        CliTestSupport.run("folder", "remove", "Docs", "--yes", "--force");

        CliTestSupport.Result r = CliTestSupport.run("sync", "Docs");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("is being removed"), r.stderr());
    }

    @Test
    void syncAfterTheAdministratorUnsharedDropsTheFolderAndKeepsTheFiles() throws Exception {
        assertTrue(server.unshare(ID));

        CliTestSupport.Result r = CliTestSupport.run("sync");

        assertTrue(r.stdout().contains("the server ended the share 'Docs'"), r.stdout() + r.stderr());
        assertEquals("alpha", Files.readString(dir.resolve("a.txt")));
        assertFalse(Files.exists(dir.resolve(".nodefilesync-folder-id")));
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void anUnsharedIdCannotBeJoinedAgain() throws Exception {
        assertTrue(server.unshare(ID));
        FolderSync sync = new FolderSync(server.channel(), server.enroll("other"), tmp.resolve("other-state"));

        FolderSync.SyncException e = org.junit.jupiter.api.Assertions.assertThrows(FolderSync.SyncException.class,
                () -> sync.manifest(ID));

        assertTrue(e instanceof FolderSync.ShareEndedException, e.getMessage());
    }
}
