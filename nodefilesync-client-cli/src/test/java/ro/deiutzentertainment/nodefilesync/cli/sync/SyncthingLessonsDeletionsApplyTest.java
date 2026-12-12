package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ClientInterceptors;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deletion lessons: what a delete may remove, how long it waits, and that nothing deleted comes back. */
class SyncthingLessonsDeletionsApplyTest extends SyncDevicesTestBase {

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

    private Optional<TFileMetadata> entry(String path) throws Exception {
        return pc.sync.manifest(FOLDER_ID).getManifest().getFilesList().stream()
                .filter(f -> FolderSync.relativePath(f).equals(path)).findFirst();
    }

    private long liveCountOnServer() throws Exception {
        return pc.sync.manifest(FOLDER_ID).getManifest().getFilesList().stream().filter(f -> !f.getDeleted()).count();
    }

    private void holdOn(Device d, List<Action> duringPause) {
        d.sync = new FolderSync(d.channel, d.credentials, d.state, Clock.systemUTC(), p -> Long.MAX_VALUE,
                FolderSync.DELETION_HOLD, time -> {
            if (!duringPause.isEmpty()) {
                try {
                    duringPause.remove(0).run();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        });
    }

    @Test
    void aDeleteOfAFileEditedOnTwoOtherDevicesNeverMakesItVanish() throws Exception {
        synced("a.txt", "v1");
        Device tab = third();
        marker(tab);
        tab.sync();
        write(laptop.file("a.txt"), "laptop edit", now() - 5000);
        write(tab.file("a.txt"), "tablet edit!", now() - 4000);
        Files.delete(pc.file("a.txt"));

        pc.sync();
        laptop.sync();
        tab.sync();
        laptop.sync();
        pc.sync();

        String winner = Files.readString(onServer("a.txt"));
        assertEquals(winner, pc.read("a.txt"));
        assertEquals(winner, laptop.read("a.txt"));
        assertEquals(winner, tab.read("a.txt"));
    }

    @Test
    void aStaleDeviceSyncingAfterTheDeleteNeverPushesTheFileBack() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome stale = laptop.sync();
        pc.sync();

        assertEquals(0, stale.entriesSent());
        assertFalse(Files.exists(laptop.file("a.txt")));
        assertFalse(Files.exists(pc.file("a.txt")));
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Test
    void aDeletionIsHeldWhileOtherDevicesStillSeeTheFileAndTheServerKeepsIt() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        boolean[] kept = new boolean[2];
        List<Action> during = new ArrayList<>();
        during.add(() -> {
            laptop.sync();
            kept[0] = Files.exists(laptop.file("a.txt"));
            kept[1] = Files.exists(onServer("a.txt"));
        });
        holdOn(pc, during);

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertTrue(kept[0] && kept[1]);
        assertEquals(1, o.deletionsSent());
        assertFalse(Files.exists(laptop.file("a.txt")));
    }

    @Test
    void aDeleteFollowedByARenameOntoTheSameNameConverges() throws Exception {
        synced("a.txt", "first");
        synced("b.txt", "second");
        Files.delete(pc.file("a.txt"));
        Files.move(pc.file("b.txt"), pc.file("a.txt"));

        pc.sync();
        laptop.sync();

        assertEquals("second", laptop.read("a.txt"));
        assertFalse(Files.exists(laptop.file("b.txt")));
        assertEquals("second", Files.readString(onServer("a.txt")));
        assertFalse(Files.exists(onServer("b.txt")));
    }

    @Test
    void aDeletedFolderTreeStaysDeletedWhenAStaleDeviceSyncsLast() throws Exception {
        synced("d1/d2/f.txt", "f");
        synced("d1/g.txt", "g");
        synced("keep.txt", "k");
        Device tab = third();
        marker(tab);
        tab.sync();
        deleteTree(pc.file("d1"));
        pc.sync();
        laptop.sync();

        FolderSync.Outcome stale = tab.sync();
        pc.sync();
        laptop.sync();
        tab.sync();

        assertEquals(0, stale.entriesSent());
        assertEquals(List.of(".nodefilesync-folder-id", "keep.txt"), tab.names());
        assertEquals(List.of(".nodefilesync-folder-id", "keep.txt"), pc.names());
        assertEquals(List.of(".nodefilesync-folder-id", "keep.txt"), laptop.names());
        assertEquals(1, liveCountOnServer());
    }

    @Test
    void aFolderDeletedWhileAPushIsRunningIsNotCreatedAgain() throws Exception {
        synced("x/old.txt", "old");
        write(pc.file("new.txt"), "new data", now() - 1000);
        pc.sync = new FolderSync(ClientInterceptors.intercept(pc.channel,
                beforeCall(SyncServiceGrpc.getPushMethod(), new AtomicBoolean(), () -> deleteTree(pc.file("x")))),
                pc.credentials, pc.state, Clock.systemUTC(), p -> Long.MAX_VALUE);

        pc.sync();
        pc.sync();
        laptop.sync();

        assertFalse(Files.exists(pc.file("x")));
        assertFalse(Files.exists(laptop.file("x")));
        assertFalse(Files.exists(onServer("x/old.txt")));
        assertEquals("new data", laptop.read("new.txt"));
    }

    @Test
    void aNoteCarriesNoChunksAndADeviceThatNeverHadTheFileDoesNotFetchIt() throws Exception {
        synced("a.txt", "v1");
        synced("keep.txt", "k");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        Device tab = third();

        FolderSync.Outcome o = tab.sync();

        assertEquals(0, entry("a.txt").orElseThrow().getChunksCount());
        assertEquals(1, o.entriesReceived());
        assertEquals(List.of("keep.txt"), tab.names());
    }

    @Test
    void aFileAlreadyGoneOnTheReceiverCountsAsDoneAndNoNoteStaysPending() throws Exception {
        synced("a.txt", "v1");
        Device tab = third();
        marker(tab);
        tab.sync();
        for (Device d : List.of(pc, laptop, tab)) {
            Files.delete(d.file("a.txt"));
        }

        for (int round = 0; round < 3; round++) {
            pc.sync();
            laptop.sync();
            tab.sync();
        }

        assertTrue(entry("a.txt").isEmpty());
        assertEquals(0, liveCountOnServer());
    }

    @Test
    void localStateMatchesTheServerAfterDeletesAndExcludeChanges() throws Exception {
        synced("a.txt", "a");
        synced("b.txt", "b");
        synced("c.log", "log");
        pc.folder = pc.record("*.log");
        Files.delete(pc.file("b.txt"));
        pc.sync();
        laptop.sync();

        List<String> local = pc.names().stream().filter(n -> !n.endsWith(".log")).toList();
        List<String> remote = namesUnder(server.files.resolve("Docs"));

        assertEquals(List.of(".nodefilesync-folder-id", "a.txt"), local);
        assertEquals(remote.stream().filter(n -> !n.endsWith(".log") && !n.startsWith(".nodefilesync")).toList(),
                local.stream().filter(n -> !n.startsWith(".nodefilesync")).toList());
        assertEquals(laptop.names().stream().filter(n -> !n.endsWith(".log")).toList(), local);
    }

    @Test
    void progressNeverPassesTheTotalWhenDeletionsAreMixedWithUploads() throws Exception {
        synced("a.txt", "a");
        synced("b.txt", "b");
        Files.delete(pc.file("a.txt"));
        write(pc.file("big.bin"), "x".repeat(200_000), now() - 1000);
        List<String> bad = new ArrayList<>();

        pc.sync.sync(pc.folder, (done, total) -> {
            if (done > total || done < 0) {
                bad.add(done + "/" + total);
            }
        });

        assertTrue(bad.isEmpty(), bad.toString());
        assertEquals("x".repeat(200_000), Files.readString(onServer("big.bin")));
    }

    @Test
    void aPathExcludedHereAndIncludedAgainIsDownloadedAndNeverDeletedOnTheServer() throws Exception {
        write(pc.file("logs/x.txt"), "x", now() - 60_000);
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.folder = laptop.record("logs/");
        laptop.sync();
        assertFalse(Files.exists(laptop.file("logs/x.txt")));
        laptop.folder = laptop.record();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("x", laptop.read("logs/x.txt"));
        assertEquals("x", Files.readString(onServer("logs/x.txt")));
    }

    @Test
    void aFileDeletedWhileExcludedAndIncludedAgainIsKeptByOtherDevices() throws Exception {
        synced("f.txt", "f");
        pc.folder = pc.record("f.txt");
        Files.delete(pc.file("f.txt"));
        pc.sync();
        pc.folder = pc.record();

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("f", pc.read("f.txt"));
        assertEquals("f", laptop.read("f.txt"));
    }

    @Test
    void aFileExcludedAfterItSyncedIsNotDeletedOnTheServerOrAnotherDevice() throws Exception {
        synced("a.txt", "a");
        synced("desktop.ini", "ini");
        pc.folder = pc.record("desktop.ini");

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("ini", Files.readString(onServer("desktop.ini")));
        assertEquals("ini", laptop.read("desktop.ini"));
    }

    @Test
    void aFolderDeletedAndThenExcludedStaysGoneAndNothingIsPending() throws Exception {
        synced("sub/b.txt", "b");
        synced("keep.txt", "k");
        deleteTree(pc.file("sub"));
        pc.folder = pc.record("sub/");

        FolderSync.Outcome o = pc.sync();
        pc.sync();

        assertFalse(Files.exists(pc.file("sub")));
        assertEquals(0, o.deletionsSent());
        assertTrue(o.notTaken().isEmpty());
        assertTrue(o.kept().isEmpty());
    }

    @Test
    void aFolderHoldingOnlyAnExcludedFileIsKeptAndReportedWithoutStallingTheSync() throws Exception {
        synced("sub/b.txt", "b");
        laptop.folder = laptop.record("*.tmp");
        write(laptop.file("sub/x.tmp"), "scratch", now() - 60_000);
        Files.delete(pc.file("sub/b.txt"));
        Files.delete(pc.file("sub"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();
        FolderSync.Outcome again = laptop.sync();

        assertFalse(Files.exists(laptop.file("sub/b.txt")));
        assertEquals(1, o.kept().size());
        assertEquals("sub", o.kept().get(0).relativePath());
        assertEquals(1, again.kept().size());
        assertTrue(Files.exists(laptop.file("sub/x.tmp")));
    }

    @Test
    void aFolderGivenANewFileHereKeepsTheFileAndSendsItInsteadOfLosingIt() throws Exception {
        synced("sub/b.txt", "b");
        write(laptop.file("sub/extra.txt"), "mine", now() - 1000);
        Files.delete(pc.file("sub/b.txt"));
        Files.delete(pc.file("sub"));
        pc.sync();

        laptop.sync();
        pc.sync();

        assertEquals("mine", laptop.read("sub/extra.txt"));
        assertEquals("mine", pc.read("sub/extra.txt"));
        assertEquals("mine", Files.readString(onServer("sub/extra.txt")));
    }

    @Test
    void aBrokenLinkIsReportedWithoutBeingFollowedAndRemovingItSendsNoDelete() throws Exception {
        Files.createSymbolicLink(pc.file("dead"), Path.of("nowhere.txt"));
        write(pc.file("a.txt"), "a", now() - 60_000);
        marker(pc);
        FolderSync.Outcome first = pc.sync();
        laptop.sync();
        assertEquals(1, first.refusedHere().size());
        assertFalse(Files.isSymbolicLink(laptop.file("dead")));
        Files.delete(pc.file("dead"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertTrue(o.refusedHere().isEmpty());
        assertEquals("a", Files.readString(onServer("a.txt")));
    }

    @Test
    void aLinkInsideADeletedFolderDoesNotStopTheDelete() throws Exception {
        write(pc.file("d/f.txt"), "f", now() - 60_000);
        Files.createSymbolicLink(pc.file("d/l"), Path.of("f.txt"));
        synced("keep.txt", "k");
        deleteTree(pc.file("d"));

        pc.sync();
        laptop.sync();

        assertFalse(Files.exists(laptop.file("d"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
        assertEquals(1, liveCountOnServer());
    }

    @Test
    void anEmptyFolderRemovedOnOneDeviceIsRemovedOnTheOther() throws Exception {
        Files.createDirectories(pc.file("empty"));
        synced("a.txt", "a");
        assertTrue(Files.isDirectory(laptop.file("empty")));
        Files.delete(pc.file("empty"));

        pc.sync();
        laptop.sync();

        assertFalse(Files.exists(laptop.file("empty")));
    }

    @Test
    void aDeleteInAFolderThatWasJustJoinedIsSentRightAway() throws Exception {
        write(pc.file("a.txt"), "a", now() - 60_000);
        write(pc.file("b.txt"), "b", now() - 60_000);
        marker(pc);
        pc.sync();
        marker(laptop);
        laptop.sync();
        Files.delete(laptop.file("a.txt"));

        FolderSync.Outcome o = laptop.sync();
        pc.sync();

        assertEquals(1, o.deletionsSent());
        assertFalse(Files.exists(pc.file("a.txt")));
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Test
    void aDeviceThatLeftNeverBringsDeletedFilesBackAndDoesNotHoldTheNoteBack() throws Exception {
        synced("a.txt", "a");
        Device tab = third();
        marker(tab);
        tab.sync();
        tab.sync.leave(FOLDER_ID);
        Files.delete(pc.file("a.txt"));

        pc.sync();
        laptop.sync();
        pc.sync();
        laptop.sync();

        assertFalse(Files.exists(laptop.file("a.txt")));
        assertTrue(entry("a.txt").isEmpty());
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Disabled("Bug: a delete that could not be applied (the marker was missing, or the folder could not be written) is"
            + " still reported as applied, so the server drops the note and the next sync sends the file back as new")
    @Test
    void aDeleteThatWasStoppedByAMissingMarkerIsAppliedOnceTheMarkerIsBack() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        Files.delete(laptop.file(".nodefilesync-folder-id"));
        laptop.sync();
        marker(laptop);

        FolderSync.Outcome later = laptop.sync();

        assertEquals(1, later.deletionsApplied());
        assertFalse(Files.exists(laptop.file("a.txt")));
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Disabled("Bug: a delete that could not be applied (the marker was missing, or the folder could not be written) is"
            + " still reported as applied, so the server drops the note and the next sync sends the file back as new")
    @Test
    void aDeleteThatCouldNotBeAppliedIsReportedAndAppliedOnTheNextSync() throws Exception {
        synced("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        pc.sync();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("r-xr-xr-x"));
        FolderSync.Outcome first;
        try {
            first = laptop.sync();
        } finally {
            Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        assertEquals(1, first.notTaken().size());

        FolderSync.Outcome second = laptop.sync();

        assertEquals(1, second.deletionsApplied());
        assertFalse(Files.exists(laptop.file("sub/b.txt")));
        assertFalse(Files.exists(onServer("sub/b.txt")));
    }
}
