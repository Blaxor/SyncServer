package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The server as a device of its own shares: edits made directly in a share's folder are sent like a device's. */
class ServerDeviceTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path device;
    private Path share;
    private ServerState state;
    private ChunkStore store;
    private Coordinator coordinator;
    private ShareWriter writer;
    private ServerDevice server;

    @BeforeEach
    void setUp() throws IOException {
        device = Files.createDirectories(tmp.resolve("device"));
        Path files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        ServerFolderPathRules rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        AlertLog alerts = new AlertLog();
        new ShareJoiner(state, rules, alerts).join("Saves", "pc", FOLDER_ID);
        share = files.resolve("Saves");
        // a second member that has applied nothing keeps every deletion note
        store = new ChunkStore(rules, FreeSpace.DISK);
        coordinator = new Coordinator(state, id -> id.equals("pc") || id.equals("laptop"), alerts);
        ServerIndex index = new ServerIndex(state);
        writer = new ShareWriter(state, index, store, coordinator, rules, alerts,
                path -> new AtomicLong(Long.MAX_VALUE).get());
        server = new ServerDevice(state, index, writer, coordinator);
        coordinator.reportState(FOLDER_ID, "laptop", 0, true);
    }

    /** What the device's folder holds is pushed to the server and written to the share, as a sync does. */
    private void deviceSyncs(String... deletedPaths) throws IOException {
        TMetadata scanned = new ManifestBuilder(device).build();
        TMetadata.Builder push = scanned.toBuilder().clearFiles();
        for (TFileMetadata f : scanned.getFilesList()) {
            if (f.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE) {
                byte[] bytes = Files.readAllBytes(device.resolve(Coordinator.relativePath(f)));
                long offset = 0;
                for (TFileChunkMetadata c : f.getChunksList()) {
                    store.put(FOLDER_ID, c.getId(), Arrays.copyOfRange(bytes, (int) offset,
                            (int) (offset + c.getLength())));
                    offset += c.getLength();
                }
            }
            push.addFiles(f);
        }
        for (String path : deletedPaths) {
            TFileMetadata have = state.manifest(FOLDER_ID).getFilesList().stream()
                    .filter(f -> Coordinator.relativePath(f).equals(path)).findFirst().orElseThrow();
            push.addFiles(have.toBuilder().clearChunks().setDeleted(true));
        }
        PushResult r = coordinator.push(FOLDER_ID, "pc", coordinator.currentVersion(FOLDER_ID), push.build(),
                id -> store.has(FOLDER_ID, id));
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        writer.materialize(FOLDER_ID);
    }

    private Optional<TFileMetadata> entry(String path) {
        return state.manifest(FOLDER_ID).getFilesList().stream()
                .filter(f -> Coordinator.relativePath(f).equals(path)).findFirst();
    }

    private void seed(String name, String content) throws IOException {
        Files.writeString(device.resolve(name), content);
        deviceSyncs();
    }

    /** Looks twice, as the worker does around a deletion hold. */
    private ServerDevice.Outcome lookAfterHold() {
        ServerDevice.Outcome first = server.look(FOLDER_ID);
        assertTrue(first.held() > 0, "the deletions are held first");
        return server.look(FOLDER_ID);
    }

    @Test
    void aFileEditedInTheShareFolderIsSentToTheDevices() throws IOException {
        seed("save.dat", "one");
        long before = coordinator.currentVersion(FOLDER_ID);

        Files.writeString(share.resolve("save.dat"), "two, edited on the server");
        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(1, o.sent());
        assertEquals(before + 1, coordinator.currentVersion(FOLDER_ID));
        assertEquals(25, entry("save.dat").orElseThrow().getSize());
        assertTrue(writer.readChunk(FOLDER_ID, entry("save.dat").orElseThrow().getChunks(0).getId()).isPresent());
    }

    @Test
    void aNewFileInTheShareFolderIsSentToTheDevices() throws IOException {
        seed("save.dat", "one");

        Files.writeString(share.resolve("new.dat"), "fresh");
        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(1, o.sent());
        assertEquals(5, entry("new.dat").orElseThrow().getSize());
        assertFalse(entry("new.dat").orElseThrow().getDeleted());
    }

    @Test
    void aNewFolderWithAFileInItIsSent() throws IOException {
        Files.createDirectories(share.resolve("slots/one"));
        Files.writeString(share.resolve("slots/one/a.dat"), "aaa");

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(3, o.sent());
        assertTrue(entry("slots").isPresent());
        assertTrue(entry("slots/one/a.dat").isPresent());
    }

    @Test
    void aFileDeletedInTheShareFolderIsHeldBackThenSentAsADeletionBySomeoneNamedServer() throws IOException {
        seed("a.dat", "aaa");
        seed("b.dat", "bbb");
        long before = coordinator.currentVersion(FOLDER_ID);

        Files.delete(share.resolve("a.dat"));
        ServerDevice.Outcome first = server.look(FOLDER_ID);
        assertEquals(1, first.held());
        assertEquals(before, coordinator.currentVersion(FOLDER_ID));
        assertFalse(entry("a.dat").orElseThrow().getDeleted());

        ServerDevice.Outcome second = server.look(FOLDER_ID);
        assertEquals(1, second.deleted());
        assertTrue(entry("a.dat").orElseThrow().getDeleted());
        assertEquals(ServerDevice.ID, entry("a.dat").orElseThrow().getDeletedBy());
        assertFalse(entry("b.dat").orElseThrow().getDeleted());
    }

    @Test
    void aDeletionNoteWaitsForEveryDeviceThatHasNotAppliedIt() throws IOException {
        seed("a.dat", "aaa");

        Files.delete(share.resolve("a.dat"));
        lookAfterHold();

        assertEquals(java.util.Map.of("laptop", 1, "pc", 1), coordinator.notesWaiting(FOLDER_ID));
    }

    @Test
    void aDeletionThatAppearsDuringTheHoldRestartsTheHold() throws IOException {
        seed("a.dat", "aaa");
        seed("b.dat", "bbb");

        Files.delete(share.resolve("a.dat"));
        assertEquals(1, server.look(FOLDER_ID).held());
        Files.delete(share.resolve("b.dat"));

        ServerDevice.Outcome o = server.look(FOLDER_ID);
        assertEquals(2, o.held());
        assertEquals(0, o.deleted());
        assertFalse(entry("a.dat").orElseThrow().getDeleted());
        assertEquals(2, server.look(FOLDER_ID).deleted());
    }

    @Test
    void aFileThatIsBackAfterTheHoldIsNotDeleted() throws IOException {
        seed("a.dat", "aaa");

        Files.delete(share.resolve("a.dat"));
        assertEquals(1, server.look(FOLDER_ID).held());
        Files.writeString(share.resolve("a.dat"), "aaa");
        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(0, o.deleted());
        assertFalse(entry("a.dat").orElseThrow().getDeleted());
    }

    @Test
    void whatTheServerWroteForADevicePushIsNotTakenForAnEdit() throws IOException {
        seed("save.dat", "from the device");
        long before = coordinator.currentVersion(FOLDER_ID);

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(0, o.sent());
        assertEquals(0, o.held());
        assertEquals(before, coordinator.currentVersion(FOLDER_ID));
    }

    @Test
    void aDeviceDeletionTheServerAppliedIsNotSentBackAsANewFile() throws IOException {
        seed("a.dat", "aaa");
        Files.delete(device.resolve("a.dat"));
        deviceSyncs("a.dat");
        assertFalse(Files.exists(share.resolve("a.dat")));
        long before = coordinator.currentVersion(FOLDER_ID);

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(0, o.sent());
        assertEquals(0, o.held());
        assertEquals(before, coordinator.currentVersion(FOLDER_ID));
    }

    @Test
    void aDeviceEditIsNotRevertedByTheServerLooking() throws IOException {
        seed("save.dat", "one");
        Files.writeString(device.resolve("save.dat"), "edited on the device");
        deviceSyncs();
        long before = coordinator.currentVersion(FOLDER_ID);

        server.look(FOLDER_ID);

        assertEquals(before, coordinator.currentVersion(FOLDER_ID));
        assertEquals("edited on the device", Files.readString(share.resolve("save.dat")));
    }

    @Test
    void aFileEditedOnTheServerAfterTheDeviceDeletedItIsKeptAsAnEdit() throws IOException {
        seed("a.dat", "aaa");
        Files.delete(device.resolve("a.dat"));
        deviceSyncs("a.dat");

        Files.writeString(share.resolve("a.dat"), "written again on the server");
        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(1, o.sent());
        assertFalse(entry("a.dat").orElseThrow().getDeleted());
    }

    @Test
    void aFileEditedOnBothSidesGoesToTheNewerCopyWhenTheServerIsNewer() throws IOException {
        seed("save.dat", "one");
        TMetadata base = state.manifest(FOLDER_ID);
        pendingDeviceEdit("save.dat", "device edit", 1_000_000L);

        Files.writeString(share.resolve("save.dat"), "server edit!");
        Files.setLastModifiedTime(share.resolve("save.dat"), FileTime.fromMillis(9_000_000L));
        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(1, o.sent());
        assertEquals(12, entry("save.dat").orElseThrow().getSize());
        assertTrue(coordinator.currentVersion(FOLDER_ID) > base.getVersion());
    }

    @Test
    void aFileEditedOnBothSidesGoesToTheNewerCopyWhenTheDeviceIsNewer() throws IOException {
        seed("save.dat", "one");
        pendingDeviceEdit("save.dat", "device edit", 9_000_000L);

        Files.writeString(share.resolve("save.dat"), "server edit!");
        Files.setLastModifiedTime(share.resolve("save.dat"), FileTime.fromMillis(1_000_000L));
        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(0, o.sent());
        writer.materialize(FOLDER_ID);
        assertEquals("device edit", Files.readString(share.resolve("save.dat")));
    }

    /** The manifest holds a device's edit that has not been written to the share's folder yet. */
    private void pendingDeviceEdit(String path, String content, long modified) throws IOException {
        Files.writeString(device.resolve(path), content);
        Files.setLastModifiedTime(device.resolve(path), FileTime.fromMillis(modified));
        TMetadata scanned = new ManifestBuilder(device).build();
        TFileMetadata edited = scanned.getFilesList().stream()
                .filter(f -> Coordinator.relativePath(f).equals(path)).findFirst().orElseThrow();
        byte[] bytes = Files.readAllBytes(device.resolve(path));
        store.put(FOLDER_ID, edited.getChunks(0).getId(), bytes);
        TMetadata manifest = state.manifest(FOLDER_ID);
        TMetadata.Builder next = manifest.toBuilder().clearFiles().setVersion(manifest.getVersion() + 1);
        manifest.getFilesList().forEach(f -> next.addFiles(Coordinator.relativePath(f).equals(path) ? edited : f));
        state.putManifest(FOLDER_ID, next.build());
    }

    @Test
    void aFileADeviceEditedIsNotDeletedByTheServersDeletionOfItsOlderCopy() throws IOException {
        seed("save.dat", "one");
        pendingDeviceEdit("save.dat", "device edit", 5_000_000L);

        Files.delete(share.resolve("save.dat"));
        lookTwice();

        assertFalse(entry("save.dat").orElseThrow().getDeleted());
        writer.materialize(FOLDER_ID);
        assertEquals("device edit", Files.readString(share.resolve("save.dat")));
    }

    @Test
    void aMissingShareFolderChangesNothing() throws IOException {
        seed("a.dat", "aaa");
        long before = coordinator.currentVersion(FOLDER_ID);
        Files.delete(share.resolve("a.dat"));
        Files.delete(share.resolve(FolderMarkerFile.FILE_NAME));
        Files.delete(share);

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertTrue(o.problem().contains("missing"), o.problem());
        assertEquals(before, coordinator.currentVersion(FOLDER_ID));
        assertFalse(entry("a.dat").orElseThrow().getDeleted());
    }

    @Test
    void withoutTheFolderMarkerNothingIsDeletedButNewFilesAreSent() throws IOException {
        seed("a.dat", "aaa");
        Files.delete(share.resolve("a.dat"));
        Files.delete(share.resolve(FolderMarkerFile.FILE_NAME));
        Files.writeString(share.resolve("b.dat"), "bbb");

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(1, o.sent());
        assertEquals(0, o.held());
        assertTrue(o.deletionsStopped().contains("marker"), o.deletionsStopped());
        assertFalse(entry("a.dat").orElseThrow().getDeleted());
    }

    @Test
    void aMarkerWithAnotherShareIdStopsDeletionsToo() throws IOException {
        seed("a.dat", "aaa");
        Files.delete(share.resolve("a.dat"));
        FolderMarkerFile.write(share, "11111111-1111-1111-1111-111111111111");

        ServerDevice.Outcome o = lookTwice();

        assertEquals(0, o.deleted());
        assertFalse(entry("a.dat").orElseThrow().getDeleted());
    }

    private ServerDevice.Outcome lookTwice() {
        server.look(FOLDER_ID);
        return server.look(FOLDER_ID);
    }

    @Test
    void anEmptiedShareFolderWithoutItsMarkerDeletesNothing() throws IOException {
        seed("a.dat", "aaa");
        seed("b.dat", "bbb");
        Files.delete(share.resolve("a.dat"));
        Files.delete(share.resolve("b.dat"));
        Files.delete(share.resolve(FolderMarkerFile.FILE_NAME));

        ServerDevice.Outcome o = lookTwice();

        assertEquals(0, o.deleted());
        assertTrue(entry("a.dat").isPresent() && !entry("a.dat").get().getDeleted());
        assertTrue(entry("b.dat").isPresent() && !entry("b.dat").get().getDeleted());
    }

    @Test
    void aFolderThatCannotBeReadIsNotTakenForDeleted() throws IOException {
        Files.createDirectories(share.resolve("slots"));
        Files.writeString(share.resolve("slots/a.dat"), "aaa");
        server.look(FOLDER_ID);
        Path slots = share.resolve("slots");
        Files.setPosixFilePermissions(slots, PosixFilePermissions.fromString("---------"));
        try {
            assumeTrue(!Files.isReadable(slots), "permissions are not enforced for this user");

            ServerDevice.Outcome o = lookTwice();

            assertEquals(0, o.deleted());
            assertFalse(entry("slots/a.dat").orElseThrow().getDeleted());
        } finally {
            Files.setPosixFilePermissions(slots, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void aNameTheShareDoesNotTakeIsReportedAndNotSent() throws IOException {
        Files.writeString(share.resolve("aux.txt"), "reserved name");
        Files.writeString(share.resolve("ok.txt"), "fine");

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertTrue(entry("ok.txt").isPresent());
        assertTrue(entry("aux.txt").isEmpty());
        assertEquals(1, o.refused().size());
    }

    @Test
    void aSecondLookWithNothingChangedSendsNothing() throws IOException {
        Files.writeString(share.resolve("a.dat"), "aaa");
        server.look(FOLDER_ID);
        long before = coordinator.currentVersion(FOLDER_ID);

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertEquals(0, o.sent());
        assertEquals(before, coordinator.currentVersion(FOLDER_ID));
    }

    @Test
    void aShareThatIsBeingMovedIsLeftAlone() throws IOException {
        Files.writeString(share.resolve("a.dat"), "aaa");
        coordinator.beginMove(FOLDER_ID);

        ServerDevice.Outcome o = server.look(FOLDER_ID);

        assertFalse(o.problem().isEmpty());
        assertEquals(0, coordinator.currentVersion(FOLDER_ID));
    }

    @Test
    void pausingAShareIsKeptAcrossRestarts() {
        assertFalse(state.watchPaused(FOLDER_ID));
        state.setWatchPaused(FOLDER_ID, true);

        assertTrue(new ServerState(tmp.resolve("state")).watchPaused(FOLDER_ID));
        state.setWatchPaused(FOLDER_ID, false);
        assertFalse(new ServerState(tmp.resolve("state")).watchPaused(FOLDER_ID));
    }
}
