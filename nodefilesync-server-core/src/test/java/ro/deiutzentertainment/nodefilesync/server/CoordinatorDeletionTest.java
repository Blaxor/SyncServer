package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceApplied;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFolderDevices;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.dir;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.file;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.manifest;

class CoordinatorDeletionTest {

    private static final Predicate<String> ALL_CHUNKS = id -> true;

    @TempDir
    Path tmp;

    private ServerState state;
    private AlertLog alerts;
    private Set<String> enrolled;
    private Coordinator coordinator;

    @BeforeEach
    void setUp() {
        state = new ServerState(tmp.resolve("state"));
        state.putFolder(TServerFolder.newBuilder().setFolderId("f1").setName("Saves")
                .setPath(tmp.resolve("files/Saves").toString()).build());
        alerts = new AlertLog();
        enrolled = ConcurrentHashMap.newKeySet();
        enrolled.addAll(Set.of("pc", "laptop", "tablet"));
        coordinator = new Coordinator(state, enrolled::contains, alerts);
    }

    private static TFileMetadata deleted(TFileMetadata entry) {
        return entry.toBuilder().clearChunks().setDeleted(true).build();
    }

    private Optional<TFileMetadata> entry(String path) {
        return state.manifest("f1").getFilesList().stream().filter(f -> Coordinator.relativePath(f).equals(path))
                .findFirst();
    }

    private long push(String device, TFileMetadata... entries) {
        PushResult r = coordinator.push("f1", device, coordinator.currentVersion("f1"), manifest(entries), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        return r.newVersion();
    }

    /** A second member that has applied the current version, so notes are kept for it. */
    private void laptopJoins() {
        coordinator.reportState("f1", "laptop", coordinator.currentVersion("f1"), false);
    }

    private long pushDeletion(String device, TFileMetadata... entries) {
        return push(device, entries);
    }

    @Test
    void deletingTheCurrentVersionLeavesANoteWithTheLastChecksum() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        laptopJoins();
        long v = pushDeletion("pc", deleted(a));

        TFileMetadata note = entry("a.txt").orElseThrow();
        assertTrue(note.getDeleted());
        assertEquals("pc", note.getDeletedBy());
        assertEquals(v, note.getDeletedInVersion());
        assertEquals(a.getCheckSum(), note.getCheckSum());
        assertEquals(0, note.getChunksCount());
        assertEquals(0, note.getModifiedTimeMillis());
    }

    @Test
    void aDeleteOfADifferingVersionIsIgnoredAndTheEditIsKept() {
        push("pc", file("a.txt", "c2"));
        long before = coordinator.currentVersion("f1");

        long after = pushDeletion("laptop", deleted(file("a.txt", "c1")));

        assertEquals(before, after);
        assertFalse(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aDeleteOfAnUnknownPathChangesNothing() {
        push("pc", file("a.txt", "c1"));
        long before = coordinator.currentVersion("f1");

        assertEquals(before, pushDeletion("pc", deleted(file("none.txt", "c1"))));
        assertTrue(entry("none.txt").isEmpty());
    }

    @Test
    void aDeleteOfAnAlreadyDeletedPathChangesNothing() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        coordinator.reportState("f1", "tablet", 1, false);
        long v = pushDeletion("pc", deleted(a));

        assertEquals(v, pushDeletion("laptop", deleted(a)));
        assertEquals("pc", entry("a.txt").orElseThrow().getDeletedBy());
    }

    @Test
    void aFolderDeleteLeavesANoteForTheFolder() {
        push("pc", dir("sub"), file("sub/b.txt", "c1"));
        laptopJoins();
        pushDeletion("pc", deleted(file("sub/b.txt", "c1")), deleted(dir("sub")));

        assertTrue(entry("sub").orElseThrow().getDeleted());
        assertTrue(entry("sub/b.txt").orElseThrow().getDeleted());
    }

    @Test
    void aLinkIsDeletedOnlyWhileItsTargetIsTheOneDeleted() {
        TFileMetadata link = file("l", "").toBuilder()
                .setEntryType(ro.deiutzentertainment.nodefilesync.proto.EEntryType.E_ENTRY_TYPE_SYMLINK)
                .setSymlinkTarget("a.txt").clearChunks().setSize(0).build();
        push("pc", link);
        long before = coordinator.currentVersion("f1");

        assertEquals(before, pushDeletion("pc", deleted(link.toBuilder().setSymlinkTarget("other").build())));
        assertFalse(entry("l").orElseThrow().getDeleted());
    }

    @Test
    void aNewFileAtANotedPathReplacesTheNote() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        laptopJoins();
        pushDeletion("pc", deleted(a));
        push("pc", file("a.txt", "c9"));

        assertFalse(entry("a.txt").orElseThrow().getDeleted());
    }

    @Test
    void aNotedNameDoesNotRefuseANameThatDiffersOnlyInCase() {
        TFileMetadata a = file("Readme.txt", "c1");
        push("pc", a);
        laptopJoins();
        pushDeletion("pc", deleted(a));

        PushResult r = coordinator.push("f1", "pc", coordinator.currentVersion("f1"),
                manifest(file("README.txt", "c2")), ALL_CHUNKS);

        assertTrue(r.refusedEntries().isEmpty());
    }

    @Test
    void aNoteStaysUntilEveryMemberAppliedItsVersion() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        coordinator.reportState("f1", "laptop", coordinator.currentVersion("f1"), false);
        long v = pushDeletion("pc", deleted(a));

        coordinator.reportState("f1", "laptop", v - 1, false);
        assertTrue(entry("a.txt").isPresent());
        assertEquals(Map.of("laptop", 1), coordinator.notesWaiting("f1"));

        coordinator.reportState("f1", "laptop", v, false);
        assertTrue(entry("a.txt").isEmpty());
        assertTrue(coordinator.notesWaiting("f1").isEmpty());
    }

    @Test
    void aDeviceThatOnlyReadsCountsAsAMember() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        coordinator.reportState("f1", "tablet", 1, false);
        long v = pushDeletion("pc", deleted(a));

        assertTrue(entry("a.txt").isPresent());
        coordinator.reportState("f1", "tablet", v, false);
        assertTrue(entry("a.txt").isEmpty());
    }

    @Test
    void removingTheLaggingDeviceReleasesTheNote() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        coordinator.reportState("f1", "laptop", 1, false);
        pushDeletion("pc", deleted(a));
        assertTrue(entry("a.txt").isPresent());

        enrolled.remove("laptop");
        coordinator.releaseNotes();

        assertTrue(entry("a.txt").isEmpty());
    }

    @Test
    void pruningADeletionNoteDoesNotChangeTheVersion() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        coordinator.reportState("f1", "laptop", 1, false);
        long v = pushDeletion("pc", deleted(a));

        coordinator.reportState("f1", "laptop", v, false);

        assertEquals(v, coordinator.currentVersion("f1"));
    }

    @Test
    void aDeviceReportingAnOlderVersionThanBeforeHasLostItsState() {
        assertEquals(Coordinator.StateCheck.OK, coordinator.reportState("f1", "laptop", 5, false));
        assertEquals(Coordinator.StateCheck.LOST_STATE, coordinator.reportState("f1", "laptop", 4, false));
        assertEquals(Coordinator.StateCheck.OK, coordinator.reportState("f1", "laptop", 5, false));
    }

    @Test
    void aDeviceRejoiningIntoAnEmptyFolderStartsAfresh() {
        coordinator.reportState("f1", "laptop", 5, false);

        assertEquals(Coordinator.StateCheck.OK, coordinator.reportState("f1", "laptop", 0, true));
        assertEquals(Coordinator.StateCheck.OK, coordinator.reportState("f1", "laptop", 2, false));
    }

    @Test
    void aDeviceThatNeverReportedIsNotRefused() {
        push("pc", file("a.txt", "c1"));

        assertEquals(Coordinator.StateCheck.OK, coordinator.reportState("f1", "laptop", 0, false));
    }

    @Test
    void aLaggingMemberThatWasNotHeardFromRecentlyIsAlertedOnce() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        TFolderDevices.Builder devices = TFolderDevices.newBuilder().addDevices(TDeviceApplied.newBuilder()
                .setDeviceId("laptop").setAppliedVersion(1).setLastSeenMillis(0));
        state.putDevices("f1", devices.build());
        pushDeletion("pc", deleted(a));
        pushDeletion("pc", file("b.txt", "c3"));
        coordinator.reportState("f1", "pc", coordinator.currentVersion("f1"), false);

        assertEquals(1, alerts.list().size());
        assertTrue(alerts.list().get(0).message().contains("laptop"));
    }

    @Test
    void aLaggingMemberSeenJustNowIsNotAlerted() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        coordinator.reportState("f1", "laptop", 1, false);
        pushDeletion("pc", deleted(a));

        assertTrue(alerts.list().isEmpty());
    }

    @Test
    void anEntryDeletedAndCreatedAgainAtTheSamePathInOnePushEndsAsTheNewEntry() {
        TFileMetadata a = file("x", "c1");
        push("pc", a);
        laptopJoins();

        push("pc", deleted(a), dir("x"));

        assertEquals(EEntryType.E_ENTRY_TYPE_DIRECTORY, entry("x").orElseThrow().getEntryType());
        assertFalse(entry("x").orElseThrow().getDeleted());
    }

    @Test
    void theNewEntryIsKeptWhenItIsListedBeforeTheDeleteOfTheSamePath() {
        TFileMetadata a = file("x", "c1");
        push("pc", a);
        laptopJoins();

        push("pc", dir("x"), deleted(a));

        assertEquals(EEntryType.E_ENTRY_TYPE_DIRECTORY, entry("x").orElseThrow().getEntryType());
    }

    @Test
    void aNameThatDiffersOnlyInCaseIsAcceptedWhenTheOldNameIsDeletedInTheSamePush() {
        TFileMetadata old = file("Readme.md", "c1");
        push("pc", old);
        laptopJoins();

        PushResult r = coordinator.push("f1", "pc", coordinator.currentVersion("f1"),
                manifest(deleted(old), file("README.md", "c1")), ALL_CHUNKS);

        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        assertTrue(r.refusedEntries().isEmpty());
        assertTrue(entry("Readme.md").orElseThrow().getDeleted());
        assertFalse(entry("README.md").orElseThrow().getDeleted());
    }

    @Test
    void aNameThatDiffersOnlyInCaseIsStillRefusedWhileTheOldNameIsLive() {
        push("pc", file("Readme.md", "c1"));

        PushResult r = coordinator.push("f1", "pc", coordinator.currentVersion("f1"),
                manifest(file("README.md", "c1")), ALL_CHUNKS);

        assertEquals(1, r.refusedEntries().size());
    }
}
