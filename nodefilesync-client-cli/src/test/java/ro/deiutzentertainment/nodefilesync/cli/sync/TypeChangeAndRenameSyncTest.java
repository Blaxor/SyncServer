package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Type changes, case-only renames and folder renames reach every device without re-sending unchanged data. */
class TypeChangeAndRenameSyncTest extends SyncDevicesTestBase {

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

    private static void bytes(Path file, int size, long seed) throws Exception {
        byte[] data = new byte[size];
        new Random(seed).nextBytes(data);
        Files.createDirectories(file.getParent());
        Files.write(file, data);
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(now() - 60_000));
    }

    /** Records the order in which entries were written and removed. */
    private static final class Events implements FolderSync.Progress {
        final List<String> log = new ArrayList<>();

        @Override
        public void transferred(long doneBytes, long totalBytes) {
        }

        @Override
        public void wrote(String relativePath) {
            log.add("wrote " + relativePath);
        }

        @Override
        public void deleted(String relativePath, String byDevice) {
            log.add("deleted " + relativePath);
        }
    }

    @Test
    void aLinkReplacedByAFolderReachesEveryDevice() throws Exception {
        synced("other.txt", "other");
        Files.createSymbolicLink(pc.file("x"), Path.of("other.txt"));
        pc.sync();
        laptop.sync();
        Files.delete(pc.file("x"));
        write(pc.file("x/y.txt"), "inside", now() - 1000);

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.notTaken().size());
        assertTrue(Files.isDirectory(laptop.file("x"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
        assertEquals("inside", laptop.read("x/y.txt"));
        assertEquals("other", laptop.read("other.txt"));
    }

    @Test
    void aFolderWithSeveralFilesReplacedByAFileLeavesNothingBehindOnAnyDevice() throws Exception {
        synced("x/a.txt", "a");
        synced("x/sub/b.txt", "b");
        deleteTree(pc.file("x"));
        write(pc.file("x"), "now a file", now() - 1000);

        pc.sync();
        laptop.sync();

        assertEquals("now a file", laptop.read("x"));
        assertEquals("now a file", Files.readString(onServer("x")));
        assertEquals(List.of(".nodefilesync-folder-id", "x"), laptop.names());
        assertEquals(List.of(".nodefilesync-folder-id", "x"), namesUnder(server.files.resolve("Docs")).stream()
                .filter(n -> !n.startsWith(".nodefilesync-tmp")).toList());
    }

    @Test
    void aTypeChangeIsKeptOnTheSendingDeviceWhenAnotherDeviceEditedTheFileFirst() throws Exception {
        synced("x", "was a file");
        write(laptop.file("x"), "edited on the laptop", now());
        laptop.sync();
        Files.delete(pc.file("x"));
        write(pc.file("x/y.txt"), "inside", now() - 1000);

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.notTaken().size());
        assertEquals("inside", pc.read("x/y.txt"));
        assertEquals("edited on the laptop", Files.readString(onServer("x")));
    }

    @Test
    void aFileEditedHereIsKeptWhenAnotherDeviceReplacedItWithAFolder() throws Exception {
        synced("x", "was a file");
        synced("other.txt", "other");
        Files.delete(pc.file("x"));
        Files.createSymbolicLink(pc.file("x"), Path.of("other.txt"));
        pc.sync();
        write(laptop.file("x"), "edited on the laptop", now());

        FolderSync.Outcome o = laptop.sync();

        assertEquals("edited on the laptop", laptop.read("x"));
        assertEquals(1, o.notTaken().size());
    }

    @Test
    void aTypeChangeIsHeldBackWithItsDeletesAndSentOnceTheHoldIsOver() throws Exception {
        write(pc.file("x/a.txt"), "a", now() - 60_000);
        write(pc.file("x/b.txt"), "b", now() - 60_000);
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
        deleteTree(pc.file("x"));
        write(pc.file("x"), "now a file", now() - 1000);
        List<java.time.Duration> pauses = new ArrayList<>();
        FolderSync held = new FolderSync(pc.channel, pc.credentials, pc.state, java.time.Duration.ofSeconds(60),
                pauses::add);

        FolderSync.Outcome o = held.sync(pc.folder, QUIET);
        laptop.sync();

        assertEquals(1, pauses.size());
        assertEquals(0, o.notTaken().size());
        assertEquals("now a file", laptop.read("x"));
        assertEquals("now a file", Files.readString(onServer("x")));
    }

    @Test
    void aCaseOnlyRenameOfAFolderMovesEveryFileUnderIt() throws Exception {
        synced("Photos/a.txt", "a");
        synced("Photos/deep/b.txt", "b");
        Files.move(pc.file("Photos"), pc.file("photos-tmp"));
        Files.move(pc.file("photos-tmp"), pc.file("photos"));

        pc.sync();
        laptop.sync();

        assertEquals(List.of(".nodefilesync-folder-id", "photos", "photos/a.txt", "photos/deep", "photos/deep/b.txt"),
                laptop.names());
        assertEquals("b", laptop.read("photos/deep/b.txt"));
        assertEquals(List.of("photos", "photos/a.txt", "photos/deep", "photos/deep/b.txt"),
                namesUnder(server.files.resolve("Docs")).stream().filter(n -> n.startsWith("photos")).toList());
        assertFalse(Files.exists(onServer("Photos")));
    }

    @Test
    void aCaseOnlyRenameRemovesTheOldNameBeforeTheNewNameIsWritten() throws Exception {
        synced("Save.dat", "progress");
        Files.move(pc.file("Save.dat"), pc.file("save.dat"));
        pc.sync();
        Events events = new Events();

        laptop.sync.sync(laptop.folder, events);

        assertTrue(events.log.indexOf("deleted Save.dat") >= 0);
        assertTrue(events.log.indexOf("deleted Save.dat") < events.log.indexOf("wrote save.dat"));
        assertEquals("progress", laptop.read("save.dat"));
    }

    @Test
    void aCaseOnlyRenameThatCameBackOnAThirdDeviceEndsAsTheNewNameOnly() throws Exception {
        Device tablet = third();
        write(pc.file("Save.dat"), "progress", now() - 60_000);
        marker(pc);
        marker(laptop);
        marker(tablet);
        pc.sync();
        laptop.sync();
        tablet.sync();
        Files.move(pc.file("Save.dat"), pc.file("save.dat"));
        pc.sync();
        Files.move(laptop.file("Save.dat"), laptop.file("SAVE.DAT"));
        laptop.sync();

        tablet.sync();
        pc.sync();

        assertEquals(1, tablet.names().stream().filter(n -> n.equalsIgnoreCase("save.dat")).count());
        assertEquals(1, pc.names().stream().filter(n -> n.equalsIgnoreCase("save.dat")).count());
    }

    @Test
    void aCaseOnlyRenameIsNotAppliedOverALocalEditOfTheOldName() throws Exception {
        synced("Readme.md", "text");
        Files.move(pc.file("Readme.md"), pc.file("README.md"));
        pc.sync();
        write(laptop.file("Readme.md"), "edited on the laptop", now());

        laptop.sync();

        assertEquals("edited on the laptop", laptop.read("Readme.md"));
        assertEquals("text", pc.read("README.md"));
    }

    @Test
    void aCaseOnlyRenameStaysARenameWhenTheDeletionIsHeldBack() throws Exception {
        synced("Readme.md", "text");
        Files.move(pc.file("Readme.md"), pc.file("README.md"));
        List<java.time.Duration> pauses = new ArrayList<>();
        FolderSync held = new FolderSync(pc.channel, pc.credentials, pc.state, java.time.Duration.ofSeconds(60),
                pauses::add);

        FolderSync.Outcome o = held.sync(pc.folder, QUIET);
        laptop.sync();

        assertEquals(1, pauses.size());
        assertEquals(0, o.refusedByServer().size());
        assertEquals(List.of(".nodefilesync-folder-id", "README.md"), laptop.names());
    }

    @Test
    void renamingAFolderOfManyFilesUploadsNoFileData() throws Exception {
        for (int i = 0; i < 40; i++) {
            bytes(pc.file("big/f" + i + ".bin"), 20_000 + i, i);
        }
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
        Files.move(pc.file("big"), pc.file("renamed"));

        FolderSync.Outcome o = pc.sync();
        FolderSync.Outcome received = laptop.sync();

        assertEquals(0, o.bytesUploaded());
        assertEquals(0, o.refusedByServer().size());
        assertFalse(o.serverCopyIncomplete());
        assertEquals(40, namesUnder(onServer("renamed")).size());
        assertFalse(Files.exists(onServer("big")));
        assertEquals(40, namesUnder(laptop.file("renamed")).size());
        assertEquals(0, received.notTaken().size());
    }

    @Test
    void renamingAFolderWithOneEditedFileUploadsOnlyTheEditedFile() throws Exception {
        for (int i = 0; i < 5; i++) {
            bytes(pc.file("big/f" + i + ".bin"), 20_000, i);
        }
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
        Files.move(pc.file("big"), pc.file("renamed"));
        bytes(pc.file("renamed/f3.bin"), 20_000, 99);

        FolderSync.Outcome o = pc.sync();

        assertEquals(20_000, o.bytesUploaded());
    }

    @Test
    void aFileMovedToAnotherFolderUploadsNoFileData() throws Exception {
        bytes(pc.file("a/one.bin"), 50_000, 1);
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
        Files.createDirectories(pc.file("b"));
        Files.move(pc.file("a/one.bin"), pc.file("b/one.bin"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.bytesUploaded());
        assertFalse(o.serverCopyIncomplete());
    }
}
