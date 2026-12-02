package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceApplied;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.dir;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.file;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.manifest;

class CoordinatorPushTest {

    private static final Predicate<String> ALL_CHUNKS = id -> true;

    @TempDir
    Path tmp;

    private ServerState state;
    private Coordinator coordinator;

    @BeforeEach
    void setUp() {
        state = new ServerState(tmp.resolve("state"));
        state.putFolder(TServerFolder.newBuilder().setFolderId("f1").setName("Saves")
                .setPath(tmp.resolve("files/Saves").toString()).build());
        coordinator = new Coordinator(state);
    }

    private static List<String> paths(TMetadata m) {
        List<String> out = new ArrayList<>();
        m.getFilesList().forEach(f -> out.add(Coordinator.relativePath(f)));
        return out;
    }

    @Test
    void newFolderStartsAtVersionZero() {
        assertEquals(0, coordinator.currentVersion("f1"));
    }

    @Test
    void pushFromTheCurrentVersionIsAcceptedAndBumpsTheVersion() {
        PushResult r = coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        assertEquals(1, r.newVersion());
        assertEquals(1, coordinator.currentVersion("f1"));
    }

    @Test
    void ofTwoPushesFromOneBaseOnlyTheFirstIsAccepted() {
        PushResult first = coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        PushResult second = coordinator.push("f1", "laptop", 0, manifest(file("b.txt", "c2")), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.ACCEPTED, first.outcome());
        assertEquals(PushResult.Outcome.STALE_BASE, second.outcome());
        assertEquals(1, second.currentManifest().getVersion());
        assertEquals(List.of("a.txt"), paths(second.currentManifest()));
    }

    @Test
    void ofTwoConcurrentPushesFromOneBaseExactlyOneIsAccepted() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<PushResult> a = pool.submit(() -> {
                start.await();
                return coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
            });
            Future<PushResult> b = pool.submit(() -> {
                start.await();
                return coordinator.push("f1", "laptop", 0, manifest(file("b.txt", "c2")), ALL_CHUNKS);
            });
            start.countDown();
            int accepted = 0;
            for (Future<PushResult> f : List.of(a, b)) {
                if (f.get().outcome() == PushResult.Outcome.ACCEPTED) {
                    accepted++;
                }
            }
            assertEquals(1, accepted);
            assertEquals(1, coordinator.currentVersion("f1"));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void pushReferencingMissingChunksIsRejectedListingThem() {
        PushResult r = coordinator.push("f1", "pc", 0,
                manifest(file("a.txt", "have"), file("b.txt", "gone")), id -> id.equals("have"));
        assertEquals(PushResult.Outcome.MISSING_CHUNKS, r.outcome());
        assertEquals(List.of("gone"), r.missingChunkIds());
        assertEquals(0, coordinator.currentVersion("f1"));
    }

    @Test
    void unchangedFilesAreNotCheckedForChunksAgain() {
        coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        PushResult r = coordinator.push("f1", "pc", 1,
                manifest(file("a.txt", "c1"), file("b.txt", "c2")), id -> id.equals("c2"));
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
    }

    @Test
    void refusedWindowsNameDropsOnlyThatEntry() {
        PushResult r = coordinator.push("f1", "pc", 0,
                manifest(file("ok.txt", "c1"), file("bad:name.txt", "c2")), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        assertEquals(List.of("ok.txt"), paths(state.manifest("f1")));
        assertEquals(1, r.refusedEntries().size());
        assertEquals("bad:name.txt", r.refusedEntries().getFirst().relativePath());
    }

    @Test
    void refusedFolderNameAlsoRefusesItsContent() {
        PushResult r = coordinator.push("f1", "pc", 0,
                manifest(dir("CON"), file("CON/inside.txt", "c1"), file("ok.txt", "c2")), ALL_CHUNKS);
        assertEquals(List.of("ok.txt"), paths(state.manifest("f1")));
        assertEquals(2, r.refusedEntries().size());
    }

    @Test
    void refusedEntriesNeedNoChunks() {
        PushResult r = coordinator.push("f1", "pc", 0,
                manifest(file("ok.txt", "c1"), file("bad?.txt", "never-uploaded")), id -> id.equals("c1"));
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
    }

    @Test
    void caseClashKeepsTheNameAlreadySynced() {
        coordinator.push("f1", "pc", 0, manifest(file("Save.dat", "c1")), ALL_CHUNKS);
        PushResult r = coordinator.push("f1", "laptop", 1,
                manifest(file("Save.dat", "c1"), file("save.dat", "c2")), ALL_CHUNKS);
        assertEquals(List.of("Save.dat"), paths(state.manifest("f1")));
        assertEquals("save.dat", r.refusedEntries().getFirst().relativePath());
    }

    @Test
    void caseClashBetweenTwoNewNamesKeepsTheFirstInByteOrder() {
        coordinator.push("f1", "pc", 0, manifest(file("b.txt", "c2"), file("B.txt", "c1")), ALL_CHUNKS);
        assertEquals(List.of("B.txt"), paths(state.manifest("f1")));
    }

    @Test
    void entriesMissingFromAPushAreKeptBecauseDeletesAreNotSyncedYet() {
        coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        coordinator.push("f1", "pc", 1, manifest(file("b.txt", "c2")), ALL_CHUNKS);
        assertEquals(List.of("a.txt", "b.txt"), paths(state.manifest("f1")));
    }

    @Test
    void renameToARefusedNameDeletesNothing() {
        coordinator.push("f1", "pc", 0, manifest(file("save.dat", "c1")), ALL_CHUNKS);
        coordinator.push("f1", "pc", 1, manifest(file("save?.dat", "c1")), ALL_CHUNKS);
        assertEquals(List.of("save.dat"), paths(state.manifest("f1")));
    }

    @Test
    void anEditReplacesTheEntry() {
        coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        coordinator.push("f1", "pc", 1, manifest(file("a.txt", "c2")), ALL_CHUNKS);
        TMetadata m = state.manifest("f1");
        assertEquals(1, m.getFilesCount());
        assertEquals("c2", m.getFiles(0).getChunks(0).getId());
    }

    @Test
    void pushThatChangesNothingKeepsTheVersion() {
        coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        PushResult r = coordinator.push("f1", "pc", 1, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        assertEquals(1, r.newVersion());
    }

    @Test
    void unknownFolderIsRejected() {
        PushResult r = coordinator.push("nope", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.UNKNOWN_FOLDER, r.outcome());
    }

    @Test
    void differentChunkerVersionIsRejected() {
        TMetadata m = manifest(file("a.txt", "c1")).toBuilder().setChunkerVersion(999).build();
        PushResult r = coordinator.push("f1", "pc", 0, m, ALL_CHUNKS);
        assertEquals(PushResult.Outcome.WRONG_CHUNKER_VERSION, r.outcome());
    }

    @Test
    void pushWhileTheFolderIsMovingGetsRetryLater() {
        assertTrue(coordinator.beginMove("f1"));
        PushResult r = coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.RETRY_LATER, r.outcome());
        coordinator.endMove("f1");
        assertEquals(PushResult.Outcome.ACCEPTED,
                coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS).outcome());
    }

    @Test
    void aSecondMoveOfTheSameFolderIsRefusedWhileOneRuns() {
        assertTrue(coordinator.beginMove("f1"));
        assertFalse(coordinator.beginMove("f1"));
    }

    @Test
    void acceptedPushRecordsTheDevicesAppliedVersion() {
        coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        List<TDeviceApplied> devices = state.devices("f1").getDevicesList();
        assertEquals(1, devices.size());
        assertEquals("pc", devices.getFirst().getDeviceId());
        assertEquals(1, devices.getFirst().getAppliedVersion());
    }

    @Test
    void versionAndManifestSurviveARestart() {
        coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        Coordinator restarted = new Coordinator(new ServerState(tmp.resolve("state")));
        assertEquals(1, restarted.currentVersion("f1"));
        assertEquals(PushResult.Outcome.STALE_BASE,
                restarted.push("f1", "pc", 0, manifest(file("b.txt", "c2")), ALL_CHUNKS).outcome());
    }

    @Test
    void storedManifestCarriesTheFolderIdAndVersion() {
        coordinator.push("f1", "pc", 0, manifest(file("a.txt", "c1")), ALL_CHUNKS);
        TMetadata m = state.manifest("f1");
        assertEquals("f1", m.getId());
        assertEquals(1, m.getVersion());
    }
}
