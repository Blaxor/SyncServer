package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.InMemoryFolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFolderRemoval;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code folder remove}: this device leaves a folder, deleting its copy only when that is safe. */
class FolderRemoveTest extends SyncDevicesTestBase {

    private final Map<String, InMemoryFolderRegistry> registries = new HashMap<>();
    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();
    private final String originalHome = System.getProperty("user.home");

    @AfterEach
    void restoreHome() {
        System.setProperty("user.home", originalHome);
    }

    private InMemoryFolderRegistry registry(Device d) {
        return registries.computeIfAbsent(d.name, n -> {
            InMemoryFolderRegistry r = new InMemoryFolderRegistry();
            r.update(d.folder);
            return r;
        });
    }

    private String stdout() {
        return out.toString();
    }

    private String stderr() {
        return err.toString();
    }

    private FolderRemove remover(Device d, FolderSync sync) {
        return new FolderRemove(sync, registry(d), d.state, new PrintStream(out, true), new PrintStream(err, true));
    }

    private int remove(Device d, boolean keepFiles, boolean force) throws Exception {
        return remover(d, d.sync).run(d.folder, new FolderRemove.Options(keepFiles, force, true), q -> {
            throw new AssertionError("no question expected");
        });
    }

    private int remove(Device d) throws Exception {
        return remove(d, false, false);
    }

    private void marker(Device d) throws Exception {
        Files.writeString(d.file(FolderMarkerFile.FILE_NAME), FOLDER_ID);
    }

    /** Both devices hold a.txt and sub/b.txt, synced, each with its marker. */
    private void synced() throws Exception {
        marker(pc);
        write(pc.file("a.txt"), "alpha", now() - 60_000);
        write(pc.file("sub/b.txt"), "beta", now() - 60_000);
        pc.sync();
        marker(laptop);
        laptop.sync();
    }

    private boolean isMember(Device d) {
        return server.state().devices(FOLDER_ID).getDevicesList().stream()
                .anyMatch(m -> m.getDeviceId().equals(d.credentials.getDeviceId()));
    }

    private long deletionNotes() {
        return server.state().manifest(FOLDER_ID).getFilesList().stream().filter(TFileMetadata::getDeleted).count();
    }

    private Path stateDir(Device d) {
        return d.state.resolve("folders").resolve(FOLDER_ID);
    }

    @Test
    void removingDeletesTheLocalCopyItsStateAndItsRegistryEntry() throws Exception {
        synced();

        assertEquals(0, remove(pc), stderr());

        assertFalse(Files.exists(pc.dir));
        assertFalse(Files.exists(stateDir(pc)));
        assertTrue(registry(pc).findById(FOLDER_ID).isEmpty());
        assertTrue(stdout().contains("Removed folder 'Docs'"), stdout());
    }

    @Test
    void removingChangesNothingOnTheServerOrOnOtherDevices() throws Exception {
        synced();
        long version = serverVersion();

        assertEquals(0, remove(pc));

        assertEquals(version, serverVersion());
        assertEquals("alpha", Files.readString(onServer("a.txt")));
        assertEquals(0, deletionNotes());
        FolderSync.Outcome o = laptop.sync();
        assertEquals(0, o.deletionsApplied());
        assertEquals(List.of(FolderMarkerFile.FILE_NAME, "a.txt", "sub", "sub/b.txt"), laptop.names());
    }

    @Test
    void theQuestionShowsTheFileCountAndSizeAndTheExcludedFilesSeparately() throws Exception {
        pc.folder = pc.record("*.log");
        marker(pc);
        write(pc.file("a.txt"), "alpha", now() - 60_000);
        write(pc.file("sub/b.txt"), "beta", now() - 60_000);
        write(pc.file("debug.log"), "noisy log", now() - 60_000);
        pc.sync();
        AtomicReference<String> asked = new AtomicReference<>();

        int exit = remover(pc, pc.sync).run(pc.folder, new FolderRemove.Options(false, false, false), q -> {
            asked.set(q);
            return true;
        });

        assertEquals(0, exit, stderr());
        assertTrue(asked.get().contains("2 files (9 B)"), asked.get());
        assertTrue(asked.get().contains("1 excluded files (9 B) that exist nowhere else"), asked.get());
        assertFalse(Files.exists(pc.dir), "the excluded file is deleted too");
    }

    @Test
    void answeringNoCancelsAndDeletesNothing() throws Exception {
        synced();

        int exit = remover(pc, pc.sync).run(pc.folder, new FolderRemove.Options(false, false, false), q -> false);

        assertEquals(1, exit);
        assertTrue(Files.exists(pc.file("a.txt")));
        assertTrue(registry(pc).findById(FOLDER_ID).orElseThrow().enabled());
        assertTrue(FolderRemovalState.read(pc.state, FOLDER_ID).isEmpty());
        assertTrue(stderr().contains("cancelled"), stderr());
    }

    @Test
    void anUnsentNewFileRefusesTheRemoval() throws Exception {
        synced();
        write(pc.file("new.txt"), "fresh", now() - 60_000);

        assertEquals(1, remove(pc));

        assertTrue(stderr().contains("1 local changes were not sent"), stderr());
        assertTrue(Files.exists(pc.file("new.txt")));
        assertTrue(Files.exists(pc.file("a.txt")));
        assertTrue(FolderRemovalState.read(pc.state, FOLDER_ID).isEmpty());
    }

    @Test
    void anEditedSyncedFileCountsAsUnsent() throws Exception {
        synced();
        write(pc.file("a.txt"), "alpha edited", now() - 30_000);

        assertEquals(1, remove(pc));

        assertTrue(stderr().contains("1 local changes were not sent"), stderr());
        assertEquals("alpha edited", pc.read("a.txt"));
    }

    @Test
    void aSyncedFileTheServerNoLongerHoldsInThatVersionRefusesTheRemoval() throws Exception {
        synced();
        write(laptop.file("a.txt"), "alpha from the laptop", now() - 30_000);
        laptop.sync();

        assertEquals(1, remove(pc));

        assertTrue(stderr().contains("1 synced files are not on the server in this version"), stderr());
        assertTrue(Files.exists(pc.file("a.txt")));
    }

    @Test
    void forceSkipsTheChecksShowsTheUnsentCountAndKeepsTheUnsentFile() throws Exception {
        synced();
        write(pc.file("new.txt"), "fresh", now() - 60_000);

        assertEquals(0, remove(pc, false, true), stderr());

        assertTrue(stdout().contains("warning: 1 local changes were not sent"), stdout());
        assertEquals("fresh", pc.read("new.txt"));
        assertFalse(Files.exists(pc.file("a.txt")));
        assertTrue(FolderRemovalState.read(pc.state, FOLDER_ID).orElseThrow().getPartial());
    }

    @Test
    void leavingTellsTheServerAndDropsTheDeviceFromTheMembers() throws Exception {
        synced();
        assertTrue(isMember(pc));

        assertEquals(0, remove(pc));

        assertFalse(isMember(pc));
        assertTrue(isMember(laptop));
    }

    @Test
    void aDeviceThatLeavesNoLongerHoldsBackADeletionNote() throws Exception {
        synced();
        FolderSync later = new FolderSync(pc.channel, pc.credentials, pc.state, ahead(Duration.ofMinutes(2)),
                p -> Long.MAX_VALUE);
        Files.delete(pc.file("a.txt"));
        later.sync(pc.folder, QUIET);
        assertEquals(1, deletionNotes());

        assertEquals(0, remove(laptop, true, false), stderr());

        assertEquals(0, deletionNotes());
    }

    @Test
    void aDeviceThatLeftCanJoinAgainIntoAnEmptyFolder() throws Exception {
        synced();
        assertEquals(0, remove(pc));

        new FolderJoin(pc.sync, registry(pc)).join(FOLDER_ID, "Docs", pc.dir, List.of(), QUIET);

        assertEquals("alpha", pc.read("a.txt"));
        assertEquals("beta", pc.read("sub/b.txt"));
        assertTrue(isMember(pc));
    }

    @Test
    void anUnreachableServerRefusesTheRemovalWithoutForce() throws Exception {
        synced();
        server.close();

        assertEquals(1, remove(pc));

        assertTrue(stderr().contains("the server cannot be reached"), stderr());
        assertTrue(Files.exists(pc.file("a.txt")));
        assertTrue(registry(pc).findById(FOLDER_ID).orElseThrow().enabled());
        assertTrue(FolderRemovalState.read(pc.state, FOLDER_ID).isEmpty());
    }

    @Test
    void aForcedLeaveWithTheServerUnreachableIsSentOnTheNextContact() throws Exception {
        synced();
        ManagedChannel dead = ManagedChannelBuilder.forTarget("127.0.0.1:1").usePlaintext().build();
        try {
            FolderSync offline = new FolderSync(dead, pc.credentials, pc.state);

            int exit = remover(pc, offline).run(pc.folder, new FolderRemove.Options(false, true, true), q -> true);

            assertEquals(0, exit, stderr());
            assertFalse(Files.exists(pc.dir));
            assertEquals(List.of(FOLDER_ID), PendingLeaves.ids(pc.state));
            assertTrue(isMember(pc));
        } finally {
            dead.shutdownNow();
        }

        PendingLeaves.flush(pc.state, pc.sync);

        assertTrue(PendingLeaves.ids(pc.state).isEmpty());
        assertFalse(isMember(pc));
    }

    @Test
    void keepFilesKeepsEveryFileAndOnlyStopsSyncing() throws Exception {
        synced();
        write(pc.file("new.txt"), "fresh", now() - 60_000);

        assertEquals(0, remove(pc, true, false), stderr());

        assertEquals("alpha", pc.read("a.txt"));
        assertEquals("beta", pc.read("sub/b.txt"));
        assertEquals("fresh", pc.read("new.txt"));
        assertFalse(Files.exists(pc.file(FolderMarkerFile.FILE_NAME)));
        assertFalse(Files.exists(stateDir(pc)));
        assertTrue(registry(pc).findById(FOLDER_ID).isEmpty());
        assertFalse(isMember(pc));
    }

    @Test
    void aMissingFolderOnlyLeavesAndSaysSo() throws Exception {
        synced();
        deleteTree(pc.dir);

        assertEquals(0, remove(pc), stderr());

        assertTrue(stdout().contains("folder missing"), stdout());
        assertTrue(registry(pc).findById(FOLDER_ID).isEmpty());
        assertFalse(isMember(pc));
        assertEquals("alpha", Files.readString(onServer("a.txt")));
    }

    @Test
    void aMissingMarkerOnlyLeavesAndDeletesNothing() throws Exception {
        synced();
        Files.delete(pc.file(FolderMarkerFile.FILE_NAME));

        assertEquals(0, remove(pc), stderr());

        assertTrue(stdout().contains("folder marker missing"), stdout());
        assertEquals("alpha", pc.read("a.txt"));
        assertEquals("beta", pc.read("sub/b.txt"));
        assertTrue(registry(pc).findById(FOLDER_ID).isEmpty());
        assertFalse(isMember(pc));
    }

    @Test
    void aMarkerWithAnotherFolderIdOnlyLeavesAndDeletesNothing() throws Exception {
        synced();
        Files.writeString(pc.file(FolderMarkerFile.FILE_NAME), "11111111-2222-4333-8444-555555555555");

        assertEquals(0, remove(pc), stderr());

        assertTrue(stdout().contains("folder marker holds another folder id"), stdout());
        assertEquals("alpha", pc.read("a.txt"));
        assertEquals("11111111-2222-4333-8444-555555555555", pc.read(FolderMarkerFile.FILE_NAME));
    }

    @Test
    void anUnsyncedLinkIsKeptAndTheFileItPointsToIsUntouched() throws Exception {
        synced();
        Path outside = Files.writeString(tmp.resolve("outside.txt"), "not part of the share");
        Files.createSymbolicLink(pc.file("out.lnk"), outside);

        assertEquals(0, remove(pc, false, true), stderr());

        assertTrue(Files.isSymbolicLink(pc.file("out.lnk")));
        assertEquals("not part of the share", Files.readString(outside));
        assertFalse(Files.exists(pc.file("a.txt")));
    }

    @Test
    void aSyncedLinkIsRemovedWithoutFollowingIt() throws Exception {
        marker(pc);
        write(pc.file("a.txt"), "alpha", now() - 60_000);
        Files.createSymbolicLink(pc.file("a.lnk"), Path.of("a.txt"));
        pc.sync();

        assertEquals(0, remove(pc), stderr());

        assertFalse(Files.exists(pc.dir));
    }

    @Test
    void aFolderHoldingAKeptFileStaysWithItsParents() throws Exception {
        synced();
        write(pc.file("sub/new.txt"), "fresh", now() - 60_000);

        assertEquals(0, remove(pc, false, true), stderr());

        assertEquals("fresh", pc.read("sub/new.txt"));
        assertFalse(Files.exists(pc.file("sub/b.txt")));
        assertFalse(Files.exists(pc.file("a.txt")));
        assertTrue(Files.isDirectory(pc.file("sub")));
    }

    @Test
    void aFileChangedJustBeforeItIsDeletedIsKept() throws Exception {
        synced();
        FolderRemove remover = remover(pc, pc.sync);
        remover.beforeDelete(path -> {
            if (path.equals("sub/b.txt")) {
                try {
                    write(pc.file("sub/b.txt"), "changed meanwhile", now() - 5_000);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        });

        int exit = remover.run(pc.folder, new FolderRemove.Options(false, false, true), q -> true);

        assertEquals(0, exit, stderr());
        assertEquals("changed meanwhile", pc.read("sub/b.txt"));
        assertFalse(Files.exists(pc.file("a.txt")));
        assertEquals(List.of("sub/b.txt"), FolderRemovalState.read(pc.state, FOLDER_ID).orElseThrow()
                .getKeptPathsList());
    }

    @Test
    void aKeptFileLeavesTheShareInAPartialStateThatKeepsTheMarkerAndLists() throws Exception {
        synced();
        write(pc.file("new.txt"), "fresh", now() - 60_000);

        assertEquals(0, remove(pc, false, true));

        TFolderRemoval removal = FolderRemovalState.read(pc.state, FOLDER_ID).orElseThrow();
        assertTrue(removal.getPartial());
        assertEquals(List.of("new.txt"), removal.getKeptPathsList());
        assertTrue(Files.exists(pc.file(FolderMarkerFile.FILE_NAME)));
        assertTrue(registry(pc).findById(FOLDER_ID).isPresent());
        assertTrue(stdout().contains("again to finish"), stdout());
    }

    @Test
    void runningItAgainFinishesAPartialRemoval() throws Exception {
        synced();
        write(pc.file("new.txt"), "fresh", now() - 60_000);
        assertEquals(0, remove(pc, false, true));
        Files.delete(pc.file("new.txt"));

        assertEquals(0, remove(pc), stderr());

        assertFalse(Files.exists(pc.dir));
        assertFalse(Files.exists(stateDir(pc)));
        assertTrue(registry(pc).findById(FOLDER_ID).isEmpty());
    }

    @Test
    void runningItAgainFinishesARemovalThatWasInterrupted() throws Exception {
        synced();
        FolderRemovalState.write(pc.state, FOLDER_ID, TFolderRemoval.getDefaultInstance());
        Files.delete(pc.file("a.txt"));

        assertEquals(0, remove(pc), stderr());

        assertFalse(Files.exists(pc.dir));
        assertTrue(registry(pc).findById(FOLDER_ID).isEmpty());
        assertFalse(isMember(pc));
    }

    @Test
    void aFolderBeingRemovedIsNotSynced() throws Exception {
        synced();
        FolderRemovalState.write(pc.state, FOLDER_ID, TFolderRemoval.getDefaultInstance());

        FolderSync.SyncException e = assertThrows(FolderSync.SyncException.class, () -> pc.sync());

        assertTrue(e.getMessage().contains("is being removed"), e.getMessage());
    }

    @Test
    void theHomeFolderIsNeverDeleted() throws Exception {
        synced();
        System.setProperty("user.home", pc.dir.toString());

        assertEquals(1, remove(pc));

        assertTrue(stderr().contains("the home folder"), stderr());
        assertTrue(Files.exists(pc.file("a.txt")));
    }

    @Test
    void aFolderHoldingAnotherShareIsNeverDeleted() throws Exception {
        synced();
        registry(pc).update(new FolderRecord("11111111-2222-4333-8444-555555555555", "Inner",
                pc.dir.resolve("sub"), List.of(), true, FolderRecord.DEFAULT_SEND_DELAY));

        assertEquals(1, remove(pc));

        assertTrue(stderr().contains("holds another shared folder ('Inner')"), stderr());
        assertTrue(Files.exists(pc.file("a.txt")));
    }

    @Test
    void aShareEndedOnTheServerKeepsTheFilesWhateverWasAsked() throws Exception {
        synced();
        assertTrue(server.unshare(FOLDER_ID));

        assertEquals(0, remove(pc), stderr());

        assertTrue(stdout().contains("the server ended this share"), stdout());
        assertEquals("alpha", pc.read("a.txt"));
        assertFalse(Files.exists(pc.file(FolderMarkerFile.FILE_NAME)));
        assertTrue(registry(pc).findById(FOLDER_ID).isEmpty());
    }
}
