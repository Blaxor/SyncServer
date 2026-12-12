package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deletion lessons: renames, case changes and file or folder swaps never lose a file or leave a copy. */
class SyncthingLessonsDeletionsRenameTest extends SyncDevicesTestBase {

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


    @Test
    void aFileMovedIntoANewFolderAndRenamedEndsAsOneFileAtTheNewPath() throws Exception {
        synced("a.txt", "content");
        Files.createDirectories(pc.file("n"));
        Files.move(pc.file("a.txt"), pc.file("n/b.txt"));
        Files.move(pc.file("n/b.txt"), pc.file("n/c.txt"));

        pc.sync();
        laptop.sync();

        assertEquals(List.of(".nodefilesync-folder-id", "n", "n/c.txt"), laptop.names());
        assertEquals("content", laptop.read("n/c.txt"));
        assertEquals("content", Files.readString(onServer("n/c.txt")));
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Test
    void aFolderRenamedWhileItsInnerFilesAreExcludedStillMovesTheRest() throws Exception {
        pc.folder = pc.record("*.log");
        laptop.folder = laptop.record("*.log");
        write(pc.file("sub/a.txt"), "a", now() - 60_000);
        write(pc.file("sub/x.log"), "log", now() - 60_000);
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
        write(laptop.file("sub/own.log"), "mine", now() - 60_000);
        Files.move(pc.file("sub"), pc.file("sub2"));

        pc.sync();
        FolderSync.Outcome o = laptop.sync();

        assertEquals("a", laptop.read("sub2/a.txt"));
        assertFalse(Files.exists(laptop.file("sub/a.txt")));
        assertEquals("mine", laptop.read("sub/own.log"));
        assertEquals(1, o.kept().size());
    }

    @Test
    void aCaseOnlyRenameIsRefusedAndNoFileIsLostOnAnyDevice() throws Exception {
        synced("Readme.md", "text");
        Files.move(pc.file("Readme.md"), pc.file("README.md"));

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(1, o.refusedByServer().size());
        assertEquals(0, o.deletionsSent());
        assertEquals("text", pc.read("README.md"));
        assertEquals("text", laptop.read("Readme.md"));
        assertEquals(List.of("Readme.md"), namesUnder(server.files.resolve("Docs")).stream()
                .filter(n -> !n.startsWith(".nodefilesync")).toList());
    }

    @Test
    void aFileReplacedByAFolderOfTheSameNameIsReportedAndKeepsEveryFileOnTheSendingDevice() throws Exception {
        synced("x", "was a file");
        Files.delete(pc.file("x"));
        write(pc.file("x/y.txt"), "inside", now() - 1000);

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.notTaken().size());
        assertEquals("inside", pc.read("x/y.txt"));
        assertEquals("was a file", Files.readString(onServer("x")));
        assertEquals(0, o.deletionsSent());
    }

    @Test
    void aFolderReplacedByAFileOfTheSameNameIsReportedAndTheFileIsKeptOnTheSendingDevice() throws Exception {
        synced("x/a.txt", "a");
        deleteTree(pc.file("x"));
        write(pc.file("x"), "now a file", now() - 1000);

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.notTaken().size());
        assertEquals("now a file", pc.read("x"));
        assertTrue(Files.isDirectory(onServer("x")));
    }

    @Test
    void aFileReplacedByALinkIsReportedAndTheLinkAndItsTargetAreKept() throws Exception {
        synced("a.txt", "file");
        synced("other.txt", "other");
        Files.delete(pc.file("a.txt"));
        Files.createSymbolicLink(pc.file("a.txt"), Path.of("other.txt"));

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(1, o.notTaken().size());
        assertTrue(Files.isSymbolicLink(pc.file("a.txt")));
        assertEquals("file", laptop.read("a.txt"));
        assertEquals("other", laptop.read("other.txt"));
    }

    @Test
    void aFolderDeletedAndAFileRenamedOntoItsNameKeepsTheFileAndStillSendsTheDeletes() throws Exception {
        synced("b/inner.txt", "inner");
        synced("a.txt", "moved");
        deleteTree(pc.file("b"));
        Files.move(pc.file("a.txt"), pc.file("b"));

        FolderSync.Outcome o = pc.sync();

        assertEquals("moved", pc.read("b"));
        assertEquals(1, o.notTaken().size());
        assertTrue(o.deletionsSent() >= 1);
    }

    @Test
    void aFileMovedToAnotherNameAndThenIntoAFolderOfItsOldNameKeepsEveryFileOnTheSendingDevice() throws Exception {
        synced("f", "payload");
        Files.move(pc.file("f"), pc.file("g"));
        Files.createDirectories(pc.file("f"));
        Files.move(pc.file("g"), pc.file("f/g"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.notTaken().size());
        assertEquals("payload", pc.read("f/g"));
        assertEquals("payload", Files.readString(onServer("f")));
    }

    @Disabled("Bug: a case-only rename is refused by the server and the old name is never deleted, so the rename never syncs")
    @Test
    void aCaseOnlyRenameReachesEveryDeviceAsOneFile() throws Exception {
        synced("Readme.md", "text");
        Files.move(pc.file("Readme.md"), pc.file("README.md"));

        pc.sync();
        laptop.sync();

        assertEquals(List.of(".nodefilesync-folder-id", "README.md"), laptop.names());
        assertEquals("text", laptop.read("README.md"));
    }

    @Disabled("Bug: a type change of a path (file to folder, folder to file, file to link, link to folder) is never applied: the entry stays not taken on both sides, and a device that holds the old file fails with a raw I/O error when it receives a child of the new folder")
    @Test
    void aFileReplacedByAFolderOfTheSameNameReachesEveryDevice() throws Exception {
        synced("x", "was a file");
        Files.delete(pc.file("x"));
        write(pc.file("x/y.txt"), "inside", now() - 1000);

        pc.sync();
        laptop.sync();

        assertTrue(Files.isDirectory(laptop.file("x")));
        assertEquals("inside", laptop.read("x/y.txt"));
    }

    @Disabled("Bug: a type change of a path (file to folder, folder to file, file to link, link to folder) is never applied: the entry stays not taken on both sides, and a device that holds the old file fails with a raw I/O error when it receives a child of the new folder")
    @Test
    void aFolderReplacedByAFileOfTheSameNameReachesEveryDevice() throws Exception {
        synced("x/a.txt", "a");
        deleteTree(pc.file("x"));
        write(pc.file("x"), "now a file", now() - 1000);

        pc.sync();
        laptop.sync();

        assertEquals("now a file", laptop.read("x"));
    }

    @Disabled("Bug: a type change of a path (file to folder, folder to file, file to link, link to folder) is never applied: the entry stays not taken on both sides, and a device that holds the old file fails with a raw I/O error when it receives a child of the new folder")
    @Test
    void aFileReplacedByALinkReachesEveryDevice() throws Exception {
        synced("a.txt", "file");
        synced("other.txt", "other");
        Files.delete(pc.file("a.txt"));
        Files.createSymbolicLink(pc.file("a.txt"), Path.of("other.txt"));

        pc.sync();
        laptop.sync();

        assertTrue(Files.isSymbolicLink(laptop.file("a.txt")));
    }

    @Disabled("Bug: renaming a folder uploads every file under it again because the server does not offer chunks it already holds")
    @Test
    void renamingAFolderDoesNotUploadItsFilesAgain() throws Exception {
        byte[] big = new byte[300_000];
        new Random(5).nextBytes(big);
        Files.createDirectories(pc.file("sub"));
        Files.write(pc.file("sub/big.bin"), big);
        Files.setLastModifiedTime(pc.file("sub/big.bin"), java.nio.file.attribute.FileTime.fromMillis(now() - 60_000));
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
        Files.move(pc.file("sub"), pc.file("renamed"));

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.bytesUploaded());
        assertTrue(Files.exists(laptop.file("renamed/big.bin")));
        assertFalse(Files.exists(laptop.file("sub")));
    }
}
