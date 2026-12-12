package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.JsonFileFolderRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsJoinTest extends SyncDevicesTestBase {

    private JsonFileFolderRegistry registry;
    private FolderJoin join;
    private final AtomicLong joinerFree = new AtomicLong(Long.MAX_VALUE);
    private Path target;

    @BeforeEach
    void setUpJoiner() throws Exception {
        write(pc.file("a.txt"), "a", now() - 60_000);
        write(pc.file("sub/b.txt"), "b", now() - 60_000);
        pc.sync();
        registry = new JsonFileFolderRegistry(tmp.resolve("joiner-state/folders.json"));
        FolderSync sync = new FolderSync(laptop.channel, laptop.credentials, tmp.resolve("joiner-state"),
                java.time.Clock.systemUTC(), p -> joinerFree.get());
        join = new FolderJoin(sync, registry, p -> Long.MAX_VALUE);
        target = tmp.resolve("joiner/Docs");
    }

    @Test
    void aSecondDeviceJoiningAnEmptyFolderThenPushingAndPullingNeverHitsAnOrderingError() throws Exception {
        FolderSync.Outcome joined = join.join(FOLDER_ID, "Docs", target, List.of(), QUIET);
        write(target.resolve("from-joiner.txt"), "joiner", now() - 1000);
        FolderRecord folder = registry.findById(FOLDER_ID).orElseThrow();
        laptop.sync.sync(folder, QUIET);
        FolderSync.Outcome onPc = pc.sync();

        assertEquals(3, joined.entriesReceived());
        assertEquals(1, onPc.entriesReceived());
        assertEquals("joiner", pc.read("from-joiner.txt"));
        assertEquals(0, laptop.sync.sync(folder, QUIET).entriesReceived());
    }

    @Test
    void aJoinedFolderHoldsExactlyTheServersEntriesAndNoTemporaryFiles() throws Exception {
        join.join(FOLDER_ID, "Docs", target, List.of(), QUIET);

        List<String> names = namesUnder(target).stream().filter(n -> !n.startsWith(".nodefilesync")).toList();
        assertEquals(List.of("a.txt", "sub", "sub/b.txt"), names);
        assertFalse(Files.exists(target.resolve(FolderSync.IN_FOLDER_TEMP)));
    }

    @Test
    void joiningAgainAfterTheServerGainedFilesDuringAnInterruptedJoinBringsEverything() throws Exception {
        joinerFree.set(0);
        FolderSync.Outcome paused = join.join(FOLDER_ID, "Docs", target, List.of(), QUIET);
        assertTrue(paused.pausedForSpace());
        write(pc.file("added-meanwhile.txt"), "new", now() - 1000);
        pc.sync();
        joinerFree.set(Long.MAX_VALUE);

        FolderSync.Outcome o = join.join(FOLDER_ID, "Docs", target, List.of(), QUIET);

        assertEquals(3, o.entriesReceived());
        assertEquals("new", Files.readString(target.resolve("added-meanwhile.txt")));
        assertEquals("b", Files.readString(target.resolve("sub/b.txt")));
    }

    @Test
    void joiningTheSameShareAtAnotherPathSaysWhereItAlreadySyncs() throws Exception {
        join.join(FOLDER_ID, "Docs", target, List.of(), QUIET);

        FolderSync.SyncException e = assertThrows(FolderSync.SyncException.class,
                () -> join.join(FOLDER_ID, "Docs", tmp.resolve("joiner/Renamed"), List.of(), QUIET));

        assertTrue(e.getMessage().contains("already syncs"), e.getMessage());
        assertTrue(e.getMessage().contains(target.toString()), e.getMessage());
        assertFalse(Files.exists(tmp.resolve("joiner/Renamed")));
    }

    @Test
    void joiningIntoAFolderWhoseNameDiffersOnlyByCaseAndHoldsFilesTouchesNothing() throws Exception {
        Path other = tmp.resolve("joiner/docs");
        write(other.resolve("mine.txt"), "mine", now() - 60_000);

        assertThrows(FolderSync.SyncException.class, () -> join.join(FOLDER_ID, "Docs", other, List.of(), QUIET));

        assertEquals(List.of("mine.txt"), namesUnder(other));
        assertEquals("mine", Files.readString(other.resolve("mine.txt")));
        assertTrue(registry.findById(FOLDER_ID).isEmpty());
    }

    @Test
    void aJoinedFolderFirstSyncAfterJoiningSendsNothingBack() throws Exception {
        join.join(FOLDER_ID, "Docs", target, List.of(), QUIET);
        long version = serverVersion();

        FolderSync.Outcome o = laptop.sync.sync(registry.findById(FOLDER_ID).orElseThrow(), QUIET);

        assertEquals(0, o.entriesSent());
        assertEquals(0, o.entriesReceived());
        assertEquals(version, serverVersion());
    }
}
