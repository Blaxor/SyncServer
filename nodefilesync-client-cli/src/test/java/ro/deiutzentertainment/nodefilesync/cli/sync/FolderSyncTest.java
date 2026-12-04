package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderSyncTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path local;
    private Path clientState;
    private TestSyncServer server;
    private ManagedChannel channel;
    private FolderSync sync;
    private FolderRecord folder;

    @BeforeEach
    void setUp() throws Exception {
        local = Files.createDirectories(tmp.resolve("pc/Saves"));
        clientState = tmp.resolve("client-state");
        server = new TestSyncServer(tmp.resolve("server"));
        channel = server.channel();
        sync = new FolderSync(channel, server.enroll("pc"), clientState);
        folder = new FolderRecord(FOLDER_ID, "Saves", local, List.of("*.tmp"), true, FolderRecord.DEFAULT_SEND_DELAY);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.close();
    }

    private static byte[] randomBytes(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    private Path onServer(String relative) {
        return server.files.resolve("Saves").resolve(relative);
    }

    @Test
    void sendsNewFilesAndTheyAreIdenticalOnTheServer() throws Exception {
        Files.createDirectories(local.resolve("slot1"));
        byte[] big = randomBytes(700_000, 1);
        Files.write(local.resolve("slot1/save.dat"), big);
        Files.writeString(local.resolve("notes.txt"), "hello");
        List<long[]> progress = new ArrayList<>();

        FolderSync.Outcome o = sync.sync(folder, (done, total) -> progress.add(new long[]{done, total}));

        assertArrayEquals(big, Files.readAllBytes(onServer("slot1/save.dat")));
        assertEquals("hello", Files.readString(onServer("notes.txt")));
        assertEquals(700_005, o.bytesUploaded());
        assertFalse(o.serverCopyIncomplete());
        long[] last = progress.get(progress.size() - 1);
        assertEquals(last[1], last[0]);
        assertEquals(700_005, last[1]);
    }

    @Test
    void secondSyncWithoutChangesUploadsNothingAndKeepsTheVersion() throws Exception {
        Files.writeString(local.resolve("a.txt"), "one");
        FolderSync.Outcome first = sync.sync(folder, (d, t) -> { });

        FolderSync.Outcome second = sync.sync(folder, (d, t) -> { });

        assertEquals(0, second.bytesUploaded());
        assertEquals(0, second.entriesSent());
        assertEquals(first.version(), second.version());
    }

    @Test
    void changedFileIsSentAgainWithOnlyItsNewChunks() throws Exception {
        byte[] content = randomBytes(600_000, 2);
        Files.write(local.resolve("big.bin"), content);
        sync.sync(folder, (d, t) -> { });

        content[content.length - 10] ^= 1;
        Files.write(local.resolve("big.bin"), content);
        FolderSync.Outcome o = sync.sync(folder, (d, t) -> { });

        assertArrayEquals(content, Files.readAllBytes(onServer("big.bin")));
        assertTrue(o.bytesUploaded() > 0 && o.bytesUploaded() < content.length, "uploaded " + o.bytesUploaded());
    }

    @Test
    void resumesAfterAnInterruptedUploadWithoutResendingStoredChunks() throws Exception {
        byte[] content = randomBytes(300_000, 3);
        Files.write(local.resolve("big.bin"), content);
        server.freeBytes.set(0);
        StatusRuntimeException full = assertThrows(StatusRuntimeException.class,
                () -> sync.sync(folder, (d, t) -> { }));
        assertEquals(Status.Code.RESOURCE_EXHAUSTED, full.getStatus().getCode());

        server.freeBytes.set(Long.MAX_VALUE);
        long already = storeFirstChunkOf(content);
        FolderSync.Outcome o = sync.sync(folder, (d, t) -> { });

        assertArrayEquals(content, Files.readAllBytes(onServer("big.bin")));
        assertEquals(content.length - already, o.bytesUploaded());
    }

    /** Stores the file's first chunk on the server, as an earlier cut-off sync would have, and returns its size. */
    private long storeFirstChunkOf(byte[] content) throws Exception {
        var manifest = new ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder(local).build();
        var chunk = manifest.getFilesList().stream().filter(f -> f.getNameWithExtension().equals("big.bin"))
                .findFirst().orElseThrow().getChunks(0);
        byte[] bytes = Arrays.copyOf(content, (int) chunk.getLength());
        assertTrue(server.store.put(FOLDER_ID, chunk.getId(), bytes));
        return chunk.getLength();
    }

    @Test
    void chunkTheServerIndexPlacesInAFileEditedOnTheServerIsUploadedAgain() throws Exception {
        byte[] content = randomBytes(200_000, 4);
        Files.write(local.resolve("a.bin"), content);
        sync.sync(folder, (d, t) -> { });
        Files.write(onServer("a.bin"), randomBytes(200_000, 5));

        Files.write(local.resolve("b.bin"), content);
        FolderSync.Outcome o = sync.sync(folder, (d, t) -> { });

        assertArrayEquals(content, Files.readAllBytes(onServer("b.bin")));
        assertFalse(o.serverCopyIncomplete());
    }

    @Test
    void excludedEntriesAndTheMarkerAreNotSent() throws Exception {
        FolderMarkerFile.write(local, FOLDER_ID);
        Files.writeString(local.resolve("keep.txt"), "k");
        Files.writeString(local.resolve("scratch.tmp"), "x");

        sync.sync(folder, (d, t) -> { });

        assertTrue(Files.exists(onServer("keep.txt")));
        assertFalse(Files.exists(onServer("scratch.tmp")));
    }

    @Test
    void refusedNamesAreListedAndNotSent() throws Exception {
        Files.writeString(local.resolve("ok.txt"), "ok");
        Files.writeString(local.resolve("bad:name.txt"), "no");

        FolderSync.Outcome o = sync.sync(folder, (d, t) -> { });

        assertTrue(Files.exists(onServer("ok.txt")));
        assertFalse(Files.exists(onServer("bad:name.txt")));
        assertEquals("bad:name.txt", o.refusedHere().get(0).relativePath());
    }

    @Test
    void secondSyncOfTheSameFolderAtTheSameTimeIsRefused() throws Exception {
        Path folderState = new StateDirectory(clientState).folderDir(FOLDER_ID);
        try (StateLock ignored = StateLock.acquire(folderState)) {
            FolderSync.SyncException e = assertThrows(FolderSync.SyncException.class,
                    () -> sync.sync(folder, (d, t) -> { }));
            assertEquals("a sync of 'Saves' is already running", e.getMessage());
        }
    }
}
