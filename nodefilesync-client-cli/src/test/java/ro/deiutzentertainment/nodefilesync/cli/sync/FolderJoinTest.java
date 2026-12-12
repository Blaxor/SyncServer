package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.JsonFileFolderRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderJoinTest {

    private static final String FOLDER_ID = "3c9e2b71-8f4d-4a06-b5d2-7e1a0f6c9b38";
    private static final FolderSync.Progress QUIET = (done, total) -> { };

    @TempDir
    Path tmp;

    private TestSyncServer server;
    private ManagedChannel channel;
    private JsonFileFolderRegistry registry;
    private FolderJoin join;
    private final AtomicLong freeBytes = new AtomicLong(Long.MAX_VALUE);

    @BeforeEach
    void setUp() throws Exception {
        server = new TestSyncServer(tmp.resolve("server"));
        channel = server.channel();
        Path creatorDir = Files.createDirectories(tmp.resolve("creator/Photos"));
        Files.writeString(creatorDir.resolve("a.jpg"), "photo");
        Files.writeString(creatorDir.resolve(".hidden"), "h");
        new FolderSync(channel, server.enroll("creator"), tmp.resolve("creator-state")).sync(
                new FolderRecord(FOLDER_ID, "Photos", creatorDir, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY),
                QUIET);
        registry = new JsonFileFolderRegistry(tmp.resolve("joiner-state/folders.json"));
        FolderSync sync = new FolderSync(channel, server.enroll("joiner"), tmp.resolve("joiner-state"),
                Clock.systemUTC(), p -> freeBytes.get());
        join = new FolderJoin(sync, registry, p -> freeBytes.get());
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.close();
    }

    @Test
    void joinCreatesAMissingFolderAndFillsIt() throws Exception {
        Path target = tmp.resolve("joiner/new/Photos");

        FolderSync.Outcome o = join.join(FOLDER_ID, "Photos", target, List.of(), QUIET);

        assertEquals("photo", Files.readString(target.resolve("a.jpg")));
        assertEquals("h", Files.readString(target.resolve(".hidden")));
        assertEquals(2, o.entriesReceived());
        assertEquals(FOLDER_ID, FolderMarkerFile.read(target).orElseThrow());
        assertTrue(registry.findById(FOLDER_ID).isPresent());
    }

    @Test
    void joinIntoAnEmptyFolderWorks() throws Exception {
        Path target = Files.createDirectories(tmp.resolve("joiner/Photos"));

        join.join(FOLDER_ID, "Photos", target, List.of(), QUIET);

        assertEquals("photo", Files.readString(target.resolve("a.jpg")));
    }

    @Test
    void joinRefusesAFolderWithFiles() throws Exception {
        Path target = Files.createDirectories(tmp.resolve("joiner/Photos"));
        Files.writeString(target.resolve("mine.txt"), "x");

        FolderSync.SyncException e = assertThrows(FolderSync.SyncException.class,
                () -> join.join(FOLDER_ID, "Photos", target, List.of(), QUIET));

        assertTrue(e.getMessage().contains("not empty"), e.getMessage());
        assertTrue(registry.findById(FOLDER_ID).isEmpty());
    }

    @Test
    void joinRefusesAFolderWithOnlyAHiddenFile() throws Exception {
        Path target = Files.createDirectories(tmp.resolve("joiner/Photos"));
        Files.writeString(target.resolve(".DS_Store"), "x");

        assertThrows(FolderSync.SyncException.class, () -> join.join(FOLDER_ID, "Photos", target, List.of(), QUIET));
        assertTrue(registry.findById(FOLDER_ID).isEmpty());
    }

    @Test
    void joinRefusesWhenTheDiskCannotHoldTheFolder() throws Exception {
        freeBytes.set(3);

        FolderSync.SyncException e = assertThrows(FolderSync.SyncException.class,
                () -> join.join(FOLDER_ID, "Photos", tmp.resolve("joiner/Photos"), List.of(), QUIET));

        assertTrue(e.getMessage().contains("free space"), e.getMessage());
        assertTrue(registry.findById(FOLDER_ID).isEmpty());
    }

    @Test
    void joiningAgainResumesAnInterruptedFirstDownload() throws Exception {
        Path target = tmp.resolve("joiner/Photos");
        AtomicLong calls = new AtomicLong();
        FolderSync sync = new FolderSync(channel, server.enroll("joiner2"), tmp.resolve("joiner-state"),
                Clock.systemUTC(), p -> calls.incrementAndGet() == 1 ? 0 : Long.MAX_VALUE);
        FolderJoin first = new FolderJoin(sync, registry, p -> Long.MAX_VALUE);

        FolderSync.Outcome paused = first.join(FOLDER_ID, "Photos", target, List.of(), QUIET);
        assertTrue(paused.pausedForSpace());
        assertFalse(Files.exists(target.resolve("a.jpg")));

        FolderSync.Outcome o = first.join(FOLDER_ID, "Photos", target, List.of(), QUIET);
        assertEquals("photo", Files.readString(target.resolve("a.jpg")));
        assertEquals(2, o.entriesReceived());
    }

    @Test
    void joinOfAnUnknownFolderSaysTheServerHasNone() {
        FolderSync.SyncException e = assertThrows(FolderSync.SyncException.class,
                () -> join.join("00000000-0000-4000-8000-000000000000", "X", tmp.resolve("joiner/X"), List.of(), QUIET));

        assertTrue(e.getMessage().contains("no shared folder"), e.getMessage());
    }
}
