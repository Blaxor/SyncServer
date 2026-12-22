package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What a device removes, keeps or reports when another device's deletion reaches it. */
class DeletionApplyTest extends SyncDevicesTestBase {

    private void marker(Device d) throws Exception {
        Files.writeString(d.file(".nodefilesync-folder-id"), FOLDER_ID);
    }

    private Optional<TFileMetadata> entry(String path) throws Exception {
        return pc.sync.manifest(FOLDER_ID).getManifest().getFilesList().stream()
                .filter(f -> FolderSync.relativePath(f).equals(path)).findFirst();
    }

    private void synced(String path, String text) throws Exception {
        write(pc.file(path), text, now() - 60_000);
        pc.sync();
        laptop.sync();
    }

    @Test
    void anUnchangedFileDeletedOnAnotherDeviceIsRemovedAndNotSentBack() throws Exception {
        marker(pc);
        marker(laptop);
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(1, o.deletionsApplied());
        assertEquals(0, o.entriesSent());
        assertFalse(Files.exists(laptop.file("a.txt")));
        pc.sync();
        assertFalse(Files.exists(pc.file("a.txt")));
    }

    @Test
    void aFileWithOtherBytesOfTheSameSizeIsKeptAndSyncedAsAnEdit() throws Exception {
        marker(pc);
        marker(laptop);
        synced("a.txt", "v1");
        write(laptop.file("a.txt"), "v2", now() - 1000);
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.deletionsApplied());
        assertEquals("v2", laptop.read("a.txt"));
        assertEquals("v2", Files.readString(onServer("a.txt")));
    }

    @Test
    void aDeletedFolderWithItsFilesIsRemovedChildrenFirst() throws Exception {
        marker(pc);
        marker(laptop);
        synced("sub/deep/b.txt", "b");
        Files.delete(pc.file("sub/deep/b.txt"));
        Files.delete(pc.file("sub/deep"));
        Files.delete(pc.file("sub"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(3, o.deletionsApplied());
        assertEquals(List.of(".nodefilesync-folder-id"), laptop.names());
    }

    @Test
    void aFolderThatGainedAFileHereIsKeptAndTheFileIsSent() throws Exception {
        marker(pc);
        marker(laptop);
        synced("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        Files.delete(pc.file("sub"));
        pc.sync();
        write(laptop.file("sub/mine.txt"), "mine", now() - 1000);

        FolderSync.Outcome o = laptop.sync();

        assertFalse(Files.exists(laptop.file("sub/b.txt")));
        assertEquals("mine", laptop.read("sub/mine.txt"));
        assertEquals("mine", Files.readString(onServer("sub/mine.txt")));
        assertFalse(entry("sub").orElseThrow().getDeleted());
        assertEquals(1, o.deletionsApplied());
    }

    @Test
    void aFolderHoldingOnlyExcludedContentIsKeptReportedAndNotPushedAsNew() throws Exception {
        marker(pc);
        marker(laptop);
        synced("sub/b.txt", "b");
        laptop.folder = laptop.record("*.log");
        write(laptop.file("sub/x.log"), "log", now() - 1000);
        Files.delete(pc.file("sub/b.txt"));
        Files.delete(pc.file("sub"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();
        FolderSync.Outcome again = laptop.sync();

        assertTrue(Files.exists(laptop.file("sub/x.log")));
        assertFalse(Files.exists(laptop.file("sub/b.txt")));
        assertEquals("sub", o.kept().get(0).relativePath());
        assertEquals("kept, excluded content", o.kept().get(0).reason());
        assertEquals(1, again.kept().size());
        assertTrue(entry("sub").isEmpty() || entry("sub").orElseThrow().getDeleted());
    }

    @Test
    void aLinkIsRemovedWithoutFollowingIt() throws Exception {
        marker(pc);
        marker(laptop);
        write(pc.file("real.txt"), "real", now() - 60_000);
        Files.createSymbolicLink(pc.file("link"), java.nio.file.Path.of("real.txt"));
        pc.sync();
        laptop.sync();
        Files.delete(pc.file("link"));
        pc.sync();

        laptop.sync();

        assertFalse(Files.exists(laptop.file("link"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
        assertEquals("real", laptop.read("real.txt"));
    }

    @Test
    void aMissingMarkerStopsIncomingDeletes() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.deletionsApplied());
        assertFalse(o.deletionsStopped().isEmpty());
        assertEquals("v1", laptop.read("a.txt"));
    }

    @Test
    void aFolderThatCannotBeListedGetsNoIncomingDeletes() throws Exception {
        marker(pc);
        marker(laptop);
        synced("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        pc.sync();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("---------"));
        try {
            FolderSync.Outcome o = laptop.sync();

            assertEquals(0, o.deletionsApplied());
        } finally {
            Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        assertEquals("b", laptop.read("sub/b.txt"));
    }

    @Test
    void aDeletionNotAppliedBecauseOfAMissingMarkerIsAppliedAfterTheFixAndNotSentBack() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        laptop.sync();
        assertEquals("v1", laptop.read("a.txt"));

        marker(laptop);
        FolderSync.Outcome o = laptop.sync();
        pc.sync();

        assertEquals(1, o.deletionsApplied());
        assertFalse(Files.exists(laptop.file("a.txt")));
        assertFalse(Files.exists(pc.file("a.txt")));
    }

    @Test
    void aDeletionNotAppliedBecauseTheFolderCannotBeListedIsAppliedAfterTheFixAndNotSentBack() throws Exception {
        marker(pc);
        marker(laptop);
        synced("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        pc.sync();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("---------"));
        try {
            laptop.sync();
        } finally {
            Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }

        FolderSync.Outcome o = laptop.sync();
        pc.sync();

        assertEquals(1, o.deletionsApplied());
        assertFalse(Files.exists(laptop.file("sub/b.txt")));
        assertFalse(Files.exists(pc.file("sub/b.txt")));
    }

    @Test
    void anExcludedFileIsNotRemovedByAnIncomingDelete() throws Exception {
        marker(pc);
        marker(laptop);
        synced("a.log", "log");
        laptop.folder = laptop.record("*.log");
        Files.delete(pc.file("a.log"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.deletionsApplied());
        assertEquals("log", laptop.read("a.log"));
    }

    @Test
    void aFileAlreadyGoneHereCountsAsDoneAndTheNoteIsReleased() throws Exception {
        marker(pc);
        marker(laptop);
        synced("a.txt", "v1");
        Files.delete(laptop.file("a.txt"));
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();
        laptop.sync();
        pc.sync();

        assertEquals(0, o.deletionsApplied());
        assertTrue(entry("a.txt").isEmpty());
    }

    @Test
    void appliedDeletionsAreRepeatableAndDoNothingTheSecondTime() throws Exception {
        marker(pc);
        marker(laptop);
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        laptop.sync();

        FolderSync.Outcome again = laptop.sync();

        assertEquals(0, again.deletionsApplied());
        assertEquals(0, again.entriesSent());
    }

    @Test
    void aRenameIsCreatedBeforeTheOldNameIsDeleted() throws Exception {
        marker(pc);
        marker(laptop);
        synced("a.txt", "v1");
        Files.move(pc.file("a.txt"), pc.file("b.txt"));
        pc.sync();

        laptop.sync();

        assertEquals("v1", laptop.read("b.txt"));
        assertFalse(Files.exists(laptop.file("a.txt")));
    }

    @Test
    void aFileReplacedByAFolderOfTheSameNameIsNotRemovedByTheDelete() throws Exception {
        marker(pc);
        marker(laptop);
        synced("a", "v1");
        Files.delete(pc.file("a"));
        pc.sync();
        Files.delete(laptop.file("a"));
        write(laptop.file("a/inner.txt"), "inner", now() - 1000);

        laptop.sync();

        assertEquals("inner", Files.readString(onServer("a/inner.txt")));
    }
}
