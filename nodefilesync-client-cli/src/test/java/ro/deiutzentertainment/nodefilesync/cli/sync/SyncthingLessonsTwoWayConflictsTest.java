package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ClientInterceptors;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;

import java.nio.file.Files;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsTwoWayConflictsTest extends SyncDevicesTestBase {

    @Test
    void oneWritersRepeatedSavesNeverCreateConflictFilesAndEachArrivesInOrder() throws Exception {
        write(pc.file("a.txt"), "v0", now() - 50_000);
        pc.sync();
        laptop.sync();
        for (int i = 1; i <= 4; i++) {
            write(pc.file("a.txt"), "v" + i, now() - 40_000 + i * 1000);
            FolderSync.Outcome sent = pc.sync();
            FolderSync.Outcome got = laptop.sync();
            assertEquals(1, sent.entriesSent());
            assertEquals(1, got.entriesReceived());
            assertEquals("v" + i, laptop.read("a.txt"));
        }

        assertEquals(List.of("a.txt"), laptop.names());
        assertEquals(List.of("a.txt"), pc.names());
        assertEquals("v4", Files.readString(onServer("a.txt")));
    }

    @Test
    void editsToOneFileOnThreeDevicesConvergeOnTheNewestWithoutConflictCopies() throws Exception {
        Device tablet = third();
        write(pc.file("a.txt"), "base", now() - 600_000);
        pc.sync();
        laptop.sync();
        tablet.sync();
        write(pc.file("a.txt"), "pc edit", now() - 300_000);
        write(laptop.file("a.txt"), "laptop edit", now() - 100_000);
        write(tablet.file("a.txt"), "tablet edit", now() - 200_000);

        tablet.sync();
        pc.sync();
        laptop.sync();
        tablet.sync();
        pc.sync();

        for (Device d : List.of(pc, laptop, tablet)) {
            assertEquals("laptop edit", d.read("a.txt"), d.name);
            assertEquals(List.of("a.txt"), d.names(), d.name);
        }
        assertEquals("laptop edit", Files.readString(onServer("a.txt")));
    }

    @Test
    void anOrdinaryEditOnOneOfThreeDevicesReachesTheOthersWithoutConflictCopies() throws Exception {
        Device tablet = third();
        write(pc.file("a.txt"), "v1", now() - 60_000);
        pc.sync();
        laptop.sync();
        tablet.sync();

        write(tablet.file("a.txt"), "v2", now() - 1000);
        tablet.sync();
        laptop.sync();
        pc.sync();

        assertEquals("v2", pc.read("a.txt"));
        assertEquals("v2", laptop.read("a.txt"));
        assertEquals(List.of("a.txt"), pc.names());
        assertEquals(List.of("a.txt"), laptop.names());
    }

    @Test
    void anOfflineDeviceWithAnOlderEditDoesNotOverwriteANewerOne() throws Exception {
        write(pc.file("a.txt"), "base", now() - 600_000);
        pc.sync();
        laptop.sync();
        write(pc.file("a.txt"), "newer from pc", now() - 10_000);
        pc.sync();
        write(laptop.file("a.txt"), "older offline edit", now() - 120_000);

        FolderSync.Outcome o = laptop.sync();

        assertEquals("newer from pc", laptop.read("a.txt"));
        assertEquals("newer from pc", Files.readString(onServer("a.txt")));
        assertEquals(0, o.entriesSent());
        assertEquals(List.of("a.txt"), laptop.names());
    }

    @Test
    void anOfflineEditNewerThanTheServersCopyWins() throws Exception {
        write(pc.file("a.txt"), "base", now() - 600_000);
        pc.sync();
        laptop.sync();
        write(pc.file("a.txt"), "pc edit", now() - 300_000);
        pc.sync();
        write(laptop.file("a.txt"), "laptop edit made offline", now() - 5_000);

        laptop.sync();
        pc.sync();

        assertEquals("laptop edit made offline", pc.read("a.txt"));
        assertEquals("laptop edit made offline", Files.readString(onServer("a.txt")));
    }

    @Test
    void twoDevicesAlternatingEditsEachWinInTurnAsTheNewest() throws Exception {
        write(pc.file("log.txt"), "0", now() - 100_000);
        pc.sync();
        laptop.sync();
        for (int i = 1; i <= 4; i++) {
            Device writer = i % 2 == 1 ? laptop : pc;
            Device reader = i % 2 == 1 ? pc : laptop;
            write(writer.file("log.txt"), "round " + i, now() - 90_000 + i * 10_000);
            writer.sync();
            reader.sync();
            assertEquals("round " + i, reader.read("log.txt"));
        }

        assertEquals(List.of("log.txt"), pc.names());
        assertEquals(List.of("log.txt"), laptop.names());
    }

    @Test
    void aDeviceThatLostItsStateAndHoldsAnOlderCopyDoesNotOverwriteNewerServerData() throws Exception {
        write(laptop.file("a.txt"), "old copy", now() - 600_000);
        laptop.sync();
        write(pc.file("a.txt"), "newer", now() - 10_000);
        pc.sync();
        deleteTree(laptop.state);

        FolderSync.Outcome o = laptop.sync();

        assertEquals("newer", Files.readString(onServer("a.txt")));
        assertEquals("newer", laptop.read("a.txt"));
        assertEquals(0, o.entriesSent());
        assertEquals(List.of("a.txt"), laptop.names());
    }

    @Test
    void aDeviceThatLostItsStateMatchesTheServerByContentWithNoLocalAdditions() throws Exception {
        write(pc.file("a.txt"), "same", now() - 60_000);
        write(pc.file("sub/b.txt"), "also same", now() - 60_000);
        pc.sync();
        laptop.sync();
        long versionBefore = serverVersion();
        deleteTree(laptop.state);

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.entriesSent());
        assertEquals(0, o.entriesReceived());
        assertEquals(versionBefore, serverVersion());
    }

    @Test
    void identicalFilesOnBothSidesBeforeTheFirstSyncAreNeitherTransferredNorConflicted() throws Exception {
        write(pc.file("a.txt"), "same", now() - 60_000);
        write(pc.file("sub/b.txt"), "also same", now() - 60_000);
        pc.sync();
        write(laptop.file("a.txt"), "same", now() - 5_000);
        write(laptop.file("sub/b.txt"), "also same", now() - 9_000);

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.entriesReceived());
        assertEquals(0, o.entriesSent());
        assertEquals(0, o.bytesUploaded());
        assertEquals(List.of("a.txt", "sub", "sub/b.txt"), laptop.names());
        assertFalse(Files.exists(laptop.file(FolderSync.IN_FOLDER_TEMP)));
    }

    @Test
    void aChangeOfModeOrTimeOnlyCreatesNoConflictCopyAndMovesNoContent() throws Exception {
        write(pc.file("a.txt"), "content", now() - 60_000);
        pc.sync();
        laptop.sync();
        Files.setPosixFilePermissions(laptop.file("a.txt"), PosixFilePermissions.fromString("rw-r-----"));
        Files.setLastModifiedTime(pc.file("a.txt"), java.nio.file.attribute.FileTime.fromMillis(now() - 1000));

        FolderSync.Outcome fromPc = pc.sync();
        FolderSync.Outcome fromLaptop = laptop.sync();

        assertEquals(0, fromPc.bytesUploaded());
        assertEquals(0, fromLaptop.bytesUploaded());
        assertEquals(List.of("a.txt"), pc.names());
        assertEquals(List.of("a.txt"), laptop.names());
        assertEquals("content", laptop.read("a.txt"));
    }

    @Test
    void aContentIdenticalEditOnTheOtherDeviceCreatesNoConflictCopy() throws Exception {
        write(pc.file("a.txt"), "v1", now() - 60_000);
        pc.sync();
        laptop.sync();
        write(pc.file("a.txt"), "v2", now() - 10_000);
        write(laptop.file("a.txt"), "v2", now() - 5_000);
        Files.setPosixFilePermissions(laptop.file("a.txt"), PosixFilePermissions.fromString("rw-------"));

        pc.sync();
        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.bytesUploaded());
        assertEquals(List.of("a.txt"), laptop.names());
        assertEquals("v2", Files.readString(onServer("a.txt")));
    }

    @Test
    void sameNamedFilesInDifferentFoldersAreNotConflicts() throws Exception {
        write(pc.file("one/notes.txt"), "from one", now() - 60_000);
        write(laptop.file("two/notes.txt"), "from two", now() - 60_000);
        pc.sync();
        laptop.sync();
        pc.sync();

        for (Device d : List.of(pc, laptop)) {
            assertEquals("from one", d.read("one/notes.txt"));
            assertEquals("from two", d.read("two/notes.txt"));
            assertEquals(List.of("one", "one/notes.txt", "two", "two/notes.txt"), d.names());
        }
    }

    @Test
    void aLocalEditMadeWhileTheDownloadRunsIsKeptAndTheFileIsLeftForTheNextSync() throws Exception {
        write(pc.file("a.txt"), "v1", now() - 60_000);
        pc.sync();
        laptop.sync();
        write(pc.file("a.txt"), "v2 from pc", now() - 30_000);
        pc.sync();
        AtomicBoolean edited = new AtomicBoolean();
        FolderSync racing = new FolderSync(ClientInterceptors.intercept(laptop.channel, beforeCall(
                SyncServiceGrpc.getDownloadChunkMethod(), edited, () -> write(laptop.file("a.txt"),
                        "edited during the download", now()))), server.enroll("laptop2"), laptop.state);

        FolderSync.Outcome o = racing.sync(laptop.folder, QUIET);

        assertTrue(edited.get());
        assertEquals("edited during the download", laptop.read("a.txt"));
        assertEquals(List.of("a.txt"), o.notReady());
        assertEquals(List.of("a.txt"), laptop.names());
    }

    @Test
    void anEmptyFolderOnTheServerNeverReplacesALocallyEditedFile() throws Exception {
        Files.createDirectories(pc.file("x"));
        pc.sync();
        write(laptop.file("x"), "my edited file", now() - 1000);

        FolderSync.Outcome o = laptop.sync();

        assertEquals("my edited file", laptop.read("x"));
        assertTrue(o.notTaken().stream().map(RefusedEntry::relativePath).toList().contains("x"), o.notTaken().toString());
    }

    @Test
    @Disabled("Bug: a file received into a folder whose path is a local file makes the sync fail with a raw I/O error instead of leaving the entry untaken")
    void aFolderWithFilesOnTheServerNeverReplacesALocallyEditedFile() throws Exception {
        write(pc.file("x/inner.txt"), "inside", now() - 60_000);
        pc.sync();
        write(laptop.file("x"), "my edited file", now() - 1000);

        FolderSync.Outcome o = laptop.sync();

        assertEquals("my edited file", laptop.read("x"));
        assertTrue(o.notTaken().stream().map(RefusedEntry::relativePath).toList().contains("x"), o.notTaken().toString());
    }

    @Test
    void aLinkOnTheServerNeverReplacesALocallyEditedFile() throws Exception {
        write(pc.file("real.txt"), "target", now() - 60_000);
        Files.createSymbolicLink(pc.file("x"), java.nio.file.Path.of("real.txt"));
        pc.sync();
        write(laptop.file("x"), "my edited file", now() - 1000);

        FolderSync.Outcome o = laptop.sync();

        assertEquals("my edited file", laptop.read("x"));
        assertFalse(Files.isSymbolicLink(laptop.file("x")));
        assertTrue(o.notTaken().stream().map(RefusedEntry::relativePath).toList().contains("x"), o.notTaken().toString());
    }
}
