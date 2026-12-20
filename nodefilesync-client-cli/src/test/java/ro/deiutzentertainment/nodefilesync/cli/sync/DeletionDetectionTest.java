package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a device sends as deleted, and what the server records, when a synced file or folder is gone. */
class DeletionDetectionTest extends SyncDevicesTestBase {

    private void marker(Device d) throws Exception {
        Files.writeString(d.file(".nodefilesync-folder-id"), FOLDER_ID);
    }

    private TMetadata serverManifest() throws Exception {
        return pc.sync.manifest(FOLDER_ID).getManifest();
    }

    private Optional<TFileMetadata> entry(String path) throws Exception {
        return serverManifest().getFilesList().stream()
                .filter(f -> FolderSync.relativePath(f).equals(path)).findFirst();
    }

    private void syncedFile(String path, String text) throws Exception {
        write(pc.file(path), text, now() - 60_000);
        pc.sync();
        laptop.sync();
    }

    @Test
    void aSyncedFileThatIsGoneIsSentAsDeletedAndLeavesANote() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        Files.delete(pc.file("a.txt"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.deletionsSent());
        TFileMetadata note = entry("a.txt").orElseThrow();
        assertTrue(note.getDeleted());
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Test
    void aFileKnownOnlyFromTheManifestIsNeverSentAsDeleted() throws Exception {
        marker(laptop);
        write(pc.file("a.txt"), "aaaa", now() - 60_000);
        pc.sync();
        laptop.freeBytes.set(3);
        laptop.sync();
        laptop.freeBytes.set(Long.MAX_VALUE);

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("aaaa", laptop.read("a.txt"));
    }

    @Test
    void theDeletingDeviceDoesNotGetTheFileBack() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome again = pc.sync();

        assertEquals(0, again.entriesReceived());
        assertFalse(Files.exists(pc.file("a.txt")));
    }

    @Test
    void anotherDeviceRemovesItsUnchangedFileAndDoesNotSendItBack() throws Exception {
        marker(pc);
        marker(laptop);
        syncedFile("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.entriesSent());
        assertFalse(Files.exists(laptop.file("a.txt")));
        assertTrue(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aFileEditedOfflineBeforeTheDeleteIsKeptAndSyncedAsAnEdit() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        write(laptop.file("a.txt"), "edited offline", now() - 1000);
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();
        pc.sync();

        assertEquals(1, o.entriesSent());
        assertEquals("edited offline", Files.readString(onServer("a.txt")));
        assertEquals("edited offline", pc.read("a.txt"));
    }

    @Test
    void aDeleteOfAVersionAlreadyEditedElsewhereSendsNothingAndTheEditComesBack() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        write(laptop.file("a.txt"), "v2", now() - 1000);
        laptop.sync();
        Files.delete(pc.file("a.txt"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("v2", pc.read("a.txt"));
        assertFalse(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aFileRecreatedAfterTheDeleteIsSentAndReplacesTheNote() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        write(pc.file("a.txt"), "brand new", now() - 1000);

        pc.sync();

        assertFalse(entry("a.txt").orElseThrow().getDeleted());
        assertEquals("brand new", Files.readString(onServer("a.txt")));
    }

    @Test
    void aFolderAndItsFilesAreSentAsDeleted() throws Exception {
        marker(pc);
        syncedFile("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        Files.delete(pc.file("sub"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(2, o.deletionsSent());
        assertTrue(entry("sub").orElseThrow().getDeleted());
        assertFalse(Files.exists(onServer("sub")));
    }

    @Test
    void anEmptyFolderThatIsRemovedIsSentAsDeleted() throws Exception {
        marker(pc);
        Files.createDirectories(pc.file("empty"));
        pc.sync();
        laptop.sync();
        Files.delete(pc.file("empty"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.deletionsSent());
        assertTrue(entry("empty").orElseThrow().getDeleted());
    }

    @Test
    void anExcludedFileThatIsMissingIsNeverSentAsDeleted() throws Exception {
        marker(pc);
        syncedFile("a.log", "log");
        pc.folder = pc.record("*.log");
        Files.delete(pc.file("a.log"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(entry("a.log").orElseThrow().getDeleted());
    }

    @Test
    void aFolderThatCannotBeListedSendsNoDeletesFromIt() throws Exception {
        marker(pc);
        syncedFile("sub/b.txt", "b");
        Files.setPosixFilePermissions(pc.file("sub"), PosixFilePermissions.fromString("---------"));
        try {
            FolderSync.Outcome o = pc.sync();

            assertEquals(0, o.deletionsSent());
        } finally {
            Files.setPosixFilePermissions(pc.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        assertFalse(entry("sub/b.txt").orElseThrow().getDeleted());
    }

    @Test
    void aMissingMarkerStopsDeletionsAndSaysSo() throws Exception {
        syncedFile("a.txt", "v1");
        Files.delete(pc.file("a.txt"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(o.deletionsStopped().isEmpty());
        assertFalse(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aMarkerHoldingAnotherFolderIdStopsDeletions() throws Exception {
        syncedFile("a.txt", "v1");
        Files.writeString(pc.file(".nodefilesync-folder-id"), "00000000-0000-4000-8000-000000000000");
        Files.delete(pc.file("a.txt"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(o.deletionsStopped().isEmpty());
    }

    @Test
    void aMissingFolderRootSendsNothing() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        deleteTree(pc.dir);

        assertThrows(FolderSync.SyncException.class, () -> pc.sync());
        assertFalse(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aFileRenamedToARefusedNameIsNotDeletedElsewhere() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        Files.move(pc.file("a.txt"), pc.file("a:b.txt"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(entry("a.txt").orElseThrow().getDeleted());
        assertEquals(1, o.refusedHere().size());
    }

    @Test
    void aDeleteNextToARefusedNameInAnotherFolderIsStillSent() throws Exception {
        marker(pc);
        syncedFile("x/a.txt", "v1");
        write(pc.file("bad:name.txt"), "refused", now() - 1000);
        Files.delete(pc.file("x/a.txt"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.deletionsSent());
    }

    @Test
    void aLockedFileThatCannotBeReadIsNotSentAsDeleted() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        Files.setLastModifiedTime(pc.file("a.txt"), java.nio.file.attribute.FileTime.fromMillis(now() + 5_000));
        Files.setPosixFilePermissions(pc.file("a.txt"), PosixFilePermissions.fromString("---------"));
        try {
            FolderSync.Outcome o = pc.sync();

            assertEquals(0, o.deletionsSent());
            assertEquals(List.of("a.txt"), o.notReady());
        } finally {
            Files.setPosixFilePermissions(pc.file("a.txt"), PosixFilePermissions.fromString("rw-r--r--"));
        }
    }

    @Test
    void aNoteIsGoneOnceEveryDeviceHasSynced() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        laptop.sync();
        Files.delete(laptop.file("a.txt"));
        laptop.sync();
        laptop.sync();
        pc.sync();

        assertTrue(entry("a.txt").isEmpty());
    }

    @Test
    void aNoteStaysWhileADeviceHasNotSyncedSinceTheDelete() throws Exception {
        marker(pc);
        syncedFile("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        pc.sync();

        assertTrue(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aDeviceThatLostItsStateWithFilesInPlaceIsRefusedBeforeAnyPush() throws Exception {
        syncedFile("a.txt", "v1");
        laptop.sync();
        deleteTree(laptop.state);
        write(laptop.file("new.txt"), "unsent", now() - 1000);

        assertThrows(StatusRuntimeException.class, () -> laptop.sync());
        assertTrue(entry("new.txt").isEmpty());
    }

    @Test
    void aDeviceThatLostItsStateRejoinsIntoAnEmptyFolder() throws Exception {
        syncedFile("a.txt", "v1");
        laptop.sync();
        deleteTree(laptop.state);
        deleteTree(laptop.dir);
        Files.createDirectories(laptop.dir);

        FolderSync.Outcome o = laptop.sync();

        assertEquals(1, o.entriesReceived());
        assertEquals("v1", laptop.read("a.txt"));
    }

    @Test
    void aDeleteNeverReachesTheServerFromADeviceWithoutAMatchingLastSyncedEntry() throws Exception {
        marker(laptop);
        write(laptop.file("mine.txt"), "mine", now() - 1000);
        Files.delete(laptop.file("mine.txt"));

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertTrue(entry("mine.txt").isEmpty());
    }
}
