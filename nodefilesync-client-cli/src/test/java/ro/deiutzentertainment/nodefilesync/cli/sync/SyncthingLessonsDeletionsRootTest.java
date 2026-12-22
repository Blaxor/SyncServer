package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deletion lessons: a folder that is missing, unreadable, mounted empty or without its marker never deletes anything. */
class SyncthingLessonsDeletionsRootTest extends SyncDevicesTestBase {

    private void marker(Device d) throws Exception {
        Files.writeString(d.file(".nodefilesync-folder-id"), FOLDER_ID);
    }

    private void synced(String path, String text) throws Exception {
        write(pc.file(path), text, now() - 60_000);
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
    }

    private boolean serverHolds(String path) {
        return Files.exists(onServer(path));
    }

    private int notes() {
        return (int) server.state().manifest(FOLDER_ID).getFilesList().stream()
                .filter(f -> f.getDeleted()).count();
    }

    @Test
    void aShareRootThatVanishesStopsTheFolderAndSyncsAgainWhenItReturns() throws Exception {
        synced("a.txt", "v1");
        Path away = pc.dir.resolveSibling("Docs.away");
        Files.move(pc.dir, away);

        assertThrows(FolderSync.SyncException.class, () -> pc.sync());
        assertThrows(FolderSync.SyncException.class, () -> pc.sync());
        laptop.sync();

        assertTrue(serverHolds("a.txt"));
        assertEquals(0, notes());
        assertEquals("v1", laptop.read("a.txt"));
        Files.move(away, pc.dir);
        FolderSync.Outcome back = pc.sync();
        assertEquals(0, back.deletionsSent());
        assertEquals("v1", pc.read("a.txt"));
    }

    @Test
    void aShareRootThatCannotBeReadStopsTheFolderAndDeletesNothing() throws Exception {
        synced("a.txt", "v1");
        Files.setPosixFilePermissions(pc.dir, PosixFilePermissions.fromString("---------"));
        try {
            assertThrows(Exception.class, () -> pc.sync());
        } finally {
            Files.setPosixFilePermissions(pc.dir, PosixFilePermissions.fromString("rwxr-xr-x"));
        }

        assertTrue(serverHolds("a.txt"));
        assertEquals(0, notes());
    }

    @Test
    void aShareRootThatIsALinkToAnEmptyFolderDeletesNothing() throws Exception {
        synced("a.txt", "v1");
        Path empty = Files.createDirectories(tmp.resolve("empty-target"));
        deleteTree(pc.dir);
        Files.createSymbolicLink(pc.dir, empty);

        assertThrows(FolderSync.SyncException.class, () -> pc.sync());

        assertTrue(serverHolds("a.txt"));
        assertEquals(0, notes());
    }

    @Test
    void aFolderPointedAtANewEmptyFolderWithoutTheMarkerDeletesNothing() throws Exception {
        synced("a.txt", "v1");
        synced("sub/b.txt", "v1");
        Path fresh = Files.createDirectories(tmp.resolve("fresh/Docs"));
        pc.folder = new FolderRecord(FOLDER_ID, "Docs", fresh, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY);

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(o.deletionsStopped().isEmpty());
        assertTrue(serverHolds("a.txt"));
        assertTrue(serverHolds("sub/b.txt"));
        assertEquals("v1", laptop.read("a.txt"));
    }

    @Test
    void aMissingMarkerNamesTheMarkerStopsDeletionsAndLeavesRemoteFilesIntact() throws Exception {
        synced("a.txt", "v1");
        synced("b.txt", "v1");
        Files.delete(pc.file(".nodefilesync-folder-id"));
        Files.delete(pc.file("a.txt"));
        Files.delete(pc.file("b.txt"));

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertTrue(o.deletionsStopped().contains("marker"), o.deletionsStopped());
        assertEquals(0, o.deletionsSent());
        assertEquals(0, notes());
        assertEquals("v1", laptop.read("a.txt"));
        assertEquals("v1", Files.readString(onServer("b.txt")));
    }

    @Test
    void aMissingMarkerWithLeftoverTemporaryDataStillStopsDeletions() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file(".nodefilesync-folder-id"));
        Files.delete(pc.file("a.txt"));
        write(pc.file(FolderSync.IN_FOLDER_TEMP + "/leftover.part"), "half", now() - 60_000);

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(o.deletionsStopped().isEmpty());
        assertTrue(Files.exists(pc.file(FolderSync.IN_FOLDER_TEMP + "/leftover.part")));
        assertTrue(serverHolds("a.txt"));
    }

    @Test
    void aSubfolderThatCannotBeReadKeepsItsServerFilesAndDeletesWorkOnceItCan() throws Exception {
        synced("sub/b.txt", "b");
        synced("keep.txt", "k");
        Files.setPosixFilePermissions(pc.file("sub"), PosixFilePermissions.fromString("---------"));
        try {
            FolderSync.Outcome o = pc.sync();
            assertEquals(0, o.deletionsSent());
        } finally {
            Files.setPosixFilePermissions(pc.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        assertTrue(serverHolds("sub/b.txt"));
        pc.sync();
        Files.delete(pc.file("sub/b.txt"));

        FolderSync.Outcome later = pc.sync();

        assertEquals(1, later.deletionsSent());
        assertFalse(serverHolds("sub/b.txt"));
    }

    @Test
    void aFolderWhoseParentIsMissingIsNotCreatedAgain() throws Exception {
        synced("a.txt", "v1");
        Path parent = tmp.resolve("mountpoint");
        Path gone = parent.resolve("Docs");
        pc.folder = new FolderRecord(FOLDER_ID, "Docs", gone, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY);

        assertThrows(FolderSync.SyncException.class, () -> pc.sync());

        assertFalse(Files.exists(parent));
        assertTrue(serverHolds("a.txt"));
    }
}
