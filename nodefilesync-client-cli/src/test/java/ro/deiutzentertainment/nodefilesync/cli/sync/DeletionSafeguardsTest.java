package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The safeguard rules end to end: emptied or vanished folders, wrong clocks, restarts, late joiners and replay. */
class DeletionSafeguardsTest extends SyncDevicesTestBase {

    private void marker(Device d) throws Exception {
        Files.writeString(d.file(".nodefilesync-folder-id"), FOLDER_ID);
    }

    private Optional<TFileMetadata> entry(String path) throws Exception {
        return pc.sync.manifest(FOLDER_ID).getManifest().getFilesList().stream()
                .filter(f -> FolderSync.relativePath(f).equals(path)).findFirst();
    }

    /** Writes the file on the pc and brings the pc and the laptop to the same state with a marker each. */
    private void synced(String path, String text) throws Exception {
        write(pc.file(path), text, now() - 60_000);
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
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

    /** Makes every call of the device fail as if the server could not be reached while the flag is set. */
    private void cutOff(Device d, AtomicBoolean down) {
        ClientInterceptor interceptor = new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                if (down.get()) {
                    throw new StatusRuntimeException(Status.UNAVAILABLE);
                }
                return next.newCall(method, options);
            }
        };
        d.sync = new FolderSync(ClientInterceptors.intercept(d.channel, interceptor), d.credentials, d.state,
                Clock.systemUTC(), p -> Long.MAX_VALUE);
    }

    /** A new sync object over the same state folder, as after the program was started again. */
    private void restart(Device d) {
        d.sync = new FolderSync(d.channel, d.credentials, d.state, Clock.systemUTC(), p -> Long.MAX_VALUE);
    }

    @Test
    void aCompleteRmRfOfTheFolderDeletesNothingOnTheServerOrAnotherDevice() throws Exception {
        synced("a.txt", "v1");
        synced("sub/b.txt", "v1");
        deleteTree(pc.dir);

        assertThrows(FolderSync.SyncException.class, () -> pc.sync());
        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.deletionsApplied());
        assertEquals("v1", laptop.read("a.txt"));
        assertEquals("v1", Files.readString(onServer("sub/b.txt")));
    }

    @Test
    void anRmRfOfAllFilesThatLeavesTheFolderAndMarkerSpreads() throws Exception {
        synced("a.txt", "v1");
        synced("b.txt", "v1");
        Files.delete(pc.file("a.txt"));
        Files.delete(pc.file("b.txt"));

        FolderSync.Outcome sent = pc.sync();
        FolderSync.Outcome applied = laptop.sync();

        assertEquals(2, sent.deletionsSent());
        assertEquals(2, applied.deletionsApplied());
        assertEquals(List.of(".nodefilesync-folder-id"), laptop.names());
    }

    @Test
    void anInterruptedRmRfSpreadsWhatWasRemovedAndKeepsTheRest() throws Exception {
        synced("a.txt", "v1");
        synced("b.txt", "v1");
        synced("c.txt", "v1");
        Files.delete(pc.file("a.txt"));
        Files.delete(pc.file("b.txt"));

        FolderSync.Outcome sent = pc.sync();
        laptop.sync();

        assertEquals(2, sent.deletionsSent());
        assertEquals(List.of(".nodefilesync-folder-id", "c.txt"), laptop.names());
        assertEquals("v1", Files.readString(onServer("c.txt")));
    }

    @Test
    void anInterruptedRmRfInsideASubfolderSpreadsAndKeepsTheFolder() throws Exception {
        synced("sub/a.txt", "v1");
        synced("sub/b.txt", "v1");
        Files.delete(pc.file("sub/a.txt"));

        pc.sync();
        laptop.sync();

        assertEquals(List.of(".nodefilesync-folder-id", "sub", "sub/b.txt"), laptop.names());
    }

    @Test
    void anEmptyMountWithoutTheMarkerSendsNothingAndSaysSo() throws Exception {
        synced("a.txt", "v1");
        deleteTree(pc.dir);
        Files.createDirectories(pc.dir);

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(o.deletionsStopped().isEmpty());
        assertEquals("v1", laptop.read("a.txt"));
    }

    @Test
    void aFolderMountedEmptyAndFilledAgainLosesNothing() throws Exception {
        synced("a.txt", "v1");
        deleteTree(pc.dir);
        Files.createDirectories(pc.dir);
        pc.sync();
        write(pc.file("a.txt"), "v1", now() - 60_000);
        marker(pc);

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("v1", laptop.read("a.txt"));
        assertFalse(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aDeleteFromADeviceWithAClockAnHourAheadSyncsNormally() throws Exception {
        synced("a.txt", "v1");
        Device skewed = device("skewed", ahead(Duration.ofHours(1)));
        marker(skewed);
        skewed.sync();
        Files.delete(skewed.file("a.txt"));

        FolderSync.Outcome sent = skewed.sync();
        FolderSync.Outcome applied = pc.sync();

        assertEquals(1, sent.deletionsSent());
        assertTrue(sent.clockWarning());
        assertEquals(1, applied.deletionsApplied());
        assertFalse(Files.exists(pc.file("a.txt")));
    }

    @Test
    void aDeleteFromADeviceWithAClockAnHourBehindSyncsNormally() throws Exception {
        synced("a.txt", "v1");
        Device skewed = device("skewed", ahead(Duration.ofHours(-1)));
        marker(skewed);
        skewed.sync();
        Files.delete(skewed.file("a.txt"));

        FolderSync.Outcome sent = skewed.sync();
        laptop.sync();

        assertEquals(1, sent.deletionsSent());
        assertFalse(Files.exists(laptop.file("a.txt")));
    }

    @Test
    void aHeldDeletionWhoseFileIsCreatedAgainWithOtherBytesIsKeptAndSyncedAsAnEdit() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        List<Action> during = new ArrayList<>();
        during.add(() -> write(pc.file("a.txt"), "recreated!", now() - 1000));
        holdOn(pc, during);

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("recreated!", Files.readString(onServer("a.txt")));
        assertEquals("recreated!", laptop.read("a.txt"));
    }

    @Test
    void aFolderCreatedAgainDuringTheHoldKeepsItsNewFile() throws Exception {
        synced("sub/b.txt", "v1");
        Files.delete(pc.file("sub/b.txt"));
        Files.delete(pc.file("sub"));
        List<Action> during = new ArrayList<>();
        during.add(() -> write(pc.file("sub/c.txt"), "new", now() - 1000));
        holdOn(pc, during);

        pc.sync();
        laptop.sync();

        assertFalse(Files.exists(onServer("sub/b.txt")));
        assertEquals("new", Files.readString(onServer("sub/c.txt")));
        assertEquals("new", laptop.read("sub/c.txt"));
        assertFalse(Files.exists(laptop.file("sub/b.txt")));
    }

    @Test
    void aDeletionMadeWhileTheServerIsUnreachableIsSentOnTheNextSync() throws Exception {
        synced("a.txt", "v1");
        AtomicBoolean down = new AtomicBoolean(true);
        cutOff(pc, down);
        Files.delete(pc.file("a.txt"));

        assertThrows(StatusRuntimeException.class, () -> pc.sync());
        assertEquals("v1", Files.readString(onServer("a.txt")));
        down.set(false);
        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.deletionsSent());
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Test
    void aProgramRestartBetweenTheDeleteAndTheSyncStillSendsTheDelete() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        restart(pc);

        FolderSync.Outcome o = pc.sync();

        assertEquals(1, o.deletionsSent());
    }

    @Test
    void aProgramRestartAfterApplyingADeleteDoesNotBringTheFileBack() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        laptop.sync();
        restart(laptop);

        FolderSync.Outcome o = laptop.sync();

        assertEquals(0, o.entriesSent());
        assertEquals(0, o.entriesReceived());
        assertFalse(Files.exists(laptop.file("a.txt")));
    }

    @Test
    void twoDevicesDeletingTheSameFileLeaveOneNoteAndNoError() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        Files.delete(laptop.file("a.txt"));

        FolderSync.Outcome first = pc.sync();
        FolderSync.Outcome second = laptop.sync();

        assertEquals(1, first.deletionsSent());
        assertEquals(0, second.entriesSent());
        assertFalse(Files.exists(onServer("a.txt")));
        assertFalse(Files.exists(laptop.file("a.txt")));
    }

    @Test
    void aDeviceThatJoinsAfterTheDeleteNeverReceivesTheFile() throws Exception {
        synced("a.txt", "v1");
        synced("keep.txt", "k");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        Device late = device("late", Clock.systemUTC());

        FolderSync.Outcome o = late.sync();

        assertEquals(1, o.entriesReceived());
        assertEquals(List.of("keep.txt"), late.names());
    }

    @Test
    void aDeviceThatWasOfflineAppliesTheDeleteWhenItSyncsLater() throws Exception {
        synced("a.txt", "v1");
        Device late = device("late", Clock.systemUTC());
        marker(late);
        late.sync();
        Files.delete(pc.file("a.txt"));
        pc.sync();
        laptop.sync();

        FolderSync.Outcome o = late.sync();

        assertEquals(1, o.deletionsApplied());
        assertFalse(Files.exists(late.file("a.txt")));
    }

    @Test
    void deletingTheLastFileLeavesTheFolderAndMarkerOnEveryDevice() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));

        pc.sync();
        laptop.sync();

        assertTrue(Files.isDirectory(laptop.dir));
        assertEquals(List.of(".nodefilesync-folder-id"), laptop.names());
    }

    @Test
    void aReadOnlyFileIsRemovedByAnIncomingDelete() throws Exception {
        synced("a.txt", "v1");
        Files.setPosixFilePermissions(laptop.file("a.txt"), PosixFilePermissions.fromString("r--r--r--"));
        Files.delete(pc.file("a.txt"));
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals(1, o.deletionsApplied());
        assertFalse(Files.exists(laptop.file("a.txt")));
    }

    @Test
    void aLinkRemovedLocallyIsSentAsDeletedAndTheTargetStays() throws Exception {
        write(pc.file("target.txt"), "t", now() - 60_000);
        Files.createSymbolicLink(pc.file("link"), Path.of("target.txt"));
        synced("other.txt", "o");
        Files.delete(pc.file("link"));

        FolderSync.Outcome o = pc.sync();
        laptop.sync();

        assertEquals(1, o.deletionsSent());
        assertEquals("t", Files.readString(onServer("target.txt")));
        assertFalse(Files.isSymbolicLink(laptop.file("link")));
        assertEquals("t", laptop.read("target.txt"));
    }

    @Test
    void aHundredDeletesAreSentAndAppliedInOneSync() throws Exception {
        for (int i = 0; i < 100; i++) {
            write(pc.file("many/f" + i + ".txt"), "v" + i, now() - 60_000);
        }
        synced("keep.txt", "k");
        deleteTree(pc.file("many"));

        FolderSync.Outcome sent = pc.sync();
        FolderSync.Outcome applied = laptop.sync();

        assertEquals(101, sent.deletionsSent());
        assertEquals(101, applied.deletionsApplied());
        assertEquals(List.of(".nodefilesync-folder-id", "keep.txt"), laptop.names());
    }

    @Test
    void aFileCreatedByAnotherDeviceAtTheDeletedPathReplacesTheNoteAndReachesTheDeleter() throws Exception {
        synced("a.txt", "v1");
        Files.delete(pc.file("a.txt"));
        pc.sync();
        laptop.sync();
        write(laptop.file("a.txt"), "again", now() - 1000);
        laptop.sync();

        pc.sync();

        assertEquals("again", pc.read("a.txt"));
        assertFalse(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aDeleteThatCouldNotBeAppliedIsShownAsNotReadyAndTheServerKeepsTheNote() throws Exception {
        synced("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        pc.sync();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            FolderSync.Outcome first = laptop.sync();
            FolderSync.Outcome second = laptop.sync();

            assertEquals(List.of("sub/b.txt"), first.notReady());
            assertEquals(List.of("sub/b.txt"), second.notReady());
            assertEquals(0, second.deletionsApplied());
            assertTrue(Files.exists(laptop.file("sub/b.txt")));
            assertTrue(entry("sub/b.txt").orElseThrow().getDeleted());
        } finally {
            Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }

        FolderSync.Outcome applied = laptop.sync();
        laptop.sync();

        assertEquals(1, applied.deletionsApplied());
        assertTrue(applied.notReady().isEmpty());
        assertFalse(Files.exists(laptop.file("sub/b.txt")));
        assertTrue(entry("sub/b.txt").isEmpty());
    }

    @Test
    void aDeleteUnderAFolderThatCannotBeListedStaysPendingAndIsAppliedOnceItCan() throws Exception {
        synced("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        pc.sync();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("---------"));
        try {
            laptop.sync();
            laptop.sync();

            assertTrue(entry("sub/b.txt").orElseThrow().getDeleted());
        } finally {
            Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }

        FolderSync.Outcome applied = laptop.sync();
        laptop.sync();

        assertEquals(1, applied.deletionsApplied());
        assertFalse(Files.exists(laptop.file("sub/b.txt")));
        assertTrue(entry("sub/b.txt").isEmpty());
    }

    @Test
    void aFileEditedWhileItsDeleteIsPendingWinsAsAnEdit() throws Exception {
        synced("sub/b.txt", "b");
        Files.delete(pc.file("sub/b.txt"));
        pc.sync();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            laptop.sync();
        } finally {
            Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        write(laptop.file("sub/b.txt"), "edited here", now() - 1000);

        laptop.sync();
        pc.sync();

        assertEquals("edited here", Files.readString(onServer("sub/b.txt")));
        assertEquals("edited here", pc.read("sub/b.txt"));
        assertEquals("edited here", laptop.read("sub/b.txt"));
    }
}
