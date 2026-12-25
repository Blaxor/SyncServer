package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.cli.RequestHeaders;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerServer;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;
import ro.deiutzentertainment.nodefilesync.proto.TAnnouncePeerRequest;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;

import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Syncs that take chunks from other devices, from files already here and from an earlier, unfinished download. */
class SwarmSyncTest extends SwarmTestBase {

    private static final int BIG = 1024 * 1024;

    private final List<PeerServer> serving = new ArrayList<>();
    @BeforeEach
    void joinTheFolder() throws Exception {
        pc.sync();
        laptop.sync();
    }

    @AfterEach
    void stopServing() {
        serving.forEach(PeerServer::close);
    }

    // ---- helpers

    /** Lets the device give away its chunks and waits until the server tells the others about it. */
    private HeldChunks serve(Device device, Device asking) throws Exception {
        HeldChunks held = new HeldChunks(() -> { });
        PeerServer peer = new PeerServer(0, device.channel, device.credentials, Clock.systemUTC(), System.err);
        serving.add(peer);
        peer.serve(FOLDER_ID, held);
        peer.start();
        long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (!peersOf(asking).contains(device.name)) {
            assertTrue(System.nanoTime() < end, device.name + " was not listed");
            Thread.sleep(20);
        }
        return held;
    }

    /** The ids of the file's chunks on the server, in file order. */
    private List<String> chunksOf(String path) throws Exception {
        for (TFileMetadata f : pc.sync.manifest(FOLDER_ID).getManifest().getFilesList()) {
            if (FolderSync.relativePath(f).equals(path)) {
                return f.getChunksList().stream().map(TFileChunkMetadata::getId).toList();
            }
        }
        throw new AssertionError(path + " is not on the server");
    }

    private void sendFromPc(String path, byte[] bytes) throws Exception {
        Files.write(pc.file(path), bytes);
        pc.sync();
    }

    /** Lets the server deliver this many chunks and then lose the connection. */
    private static Function<String, StatusRuntimeException> cutOffAfter(int chunks) {
        AtomicInteger answered = new AtomicInteger();
        return id -> answered.getAndIncrement() < chunks ? null : noConnection();
    }

    // ---- from other devices

    @Test
    void aFileComesFromAnotherDeviceWhenTheServerCannotSendIt() throws Exception {
        HeldChunks held = serve(pc, laptop);
        byte[] save = content(1, BIG);
        Files.write(pc.file("world.sav"), save);
        pc.sync.sync(pc.folder, QUIET, held);
        serverAnswers(laptop, id -> noConnection());

        FolderSync.Outcome outcome = laptop.sync();

        assertEquals(1, outcome.entriesReceived());
        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void aDownloadedFileCanBeFetchedFromThisDeviceAtOnce() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        AtomicInteger rescans = new AtomicInteger();
        HeldChunks held = new HeldChunks(rescans::incrementAndGet);

        laptop.sync.sync(laptop.folder, QUIET, held);

        List<String> chunks = chunksOf("world.sav");
        assertEquals(new HashSet<>(chunks), held.held(chunks));
        for (String id : chunks) {
            assertTrue(held.read(id).isPresent());
        }
        assertEquals(0, rescans.get());
    }

    @Test
    void anUnsentLocalFileCanBeFetchedAfterTheScan() throws Exception {
        HeldChunks held = new HeldChunks(() -> { });
        Files.write(pc.file("world.sav"), content(1, BIG));
        Files.createDirectory(pc.file("empty"));

        pc.sync.sync(pc.folder, QUIET, held);

        List<String> chunks = chunksOf("world.sav");
        assertEquals(new HashSet<>(chunks), held.held(chunks));
    }

    @Test
    void twoReceiversExchangeWhatEachOfThemHasAfterTheSenderLeft() throws Exception {
        third().sync();
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        List<String> chunks = chunksOf("world.sav");
        Set<String> firstHalf = Set.copyOf(chunks.subList(0, chunks.size() / 2));
        HeldChunks onLaptop = serve(laptop, tablet);
        HeldChunks onTablet = serve(tablet, laptop);
        serverAnswers(laptop, id -> firstHalf.contains(id) ? null : notOnServer());
        serverAnswers(tablet, id -> firstHalf.contains(id) ? notOnServer() : null);

        assertTrue(laptop.sync.sync(laptop.folder, QUIET, onLaptop).serverCopyIncomplete());
        assertFalse(tablet.sync.sync(tablet.folder, QUIET, onTablet).serverCopyIncomplete());
        assertFalse(laptop.sync.sync(laptop.folder, QUIET, onLaptop).serverCopyIncomplete());

        assertArrayEquals(save, Files.readAllBytes(tablet.file("world.sav")));
        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void aDeviceThatCannotBeReachedIsReportedAndTheServerIsUsed() throws Exception {
        sendFromPc("a.txt", content(1, 1000));
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        SyncServiceGrpc.newBlockingStub(pc.channel).announcePeer(TAnnouncePeerRequest.newBuilder()
                .setHeader(RequestHeaders.of(pc.credentials, Clock.systemUTC())).setPort(closedPort).build());
        // The server is slow here, so that the other device is found missing before the download is over.
        serverAnswers(laptop, id -> {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return null;
        });

        FolderSync.Outcome outcome = laptop.sync();

        assertEquals(1, outcome.entriesReceived());
        assertEquals(List.of("pc"), outcome.skippedDevices());
    }

    @Test
    void aFailingServerIsNotReportedAsASkippedDevice() throws Exception {
        HeldChunks held = serve(pc, laptop);
        Files.write(pc.file("world.sav"), content(1, BIG));
        pc.sync.sync(pc.folder, QUIET, held);
        serverAnswers(laptop, id -> noConnection());

        assertEquals(List.of(), laptop.sync().skippedDevices());
    }

    // ---- from this device

    @Test
    void contentThisDeviceHasInAnotherFileIsNotDownloaded() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        laptop.sync();
        sendFromPc("backup.sav", save);
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("backup.sav")));
        assertEquals(List.of(), List.copyOf(askedServer));
    }

    @Test
    void twoNewFilesWithTheSameContentAreDownloadedOnce() throws Exception {
        byte[] save = content(1, BIG);
        Files.write(pc.file("world.sav"), save);
        sendFromPc("backup.sav", save);
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
        assertArrayEquals(save, Files.readAllBytes(laptop.file("backup.sav")));
        assertEquals(chunksOf("world.sav").size(), askedServer.size());
    }

    // ---- continuing an unfinished download

    @Test
    void aDownloadCutOffByALostConnectionContinuesWhereItStopped() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        int chunks = chunksOf("world.sav").size();
        serverAnswers(laptop, cutOffAfter(2));
        assertThrows(StatusRuntimeException.class, laptop::sync);
        assertEquals(List.of(), laptop.names());
        askedServer.clear();
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
        assertEquals(chunks - 2, askedServer.size());
    }

    @Test
    void onlyTheMissingChunksCountAgainstTheFreeSpace() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        serverAnswers(laptop, cutOffAfter(2));
        assertThrows(StatusRuntimeException.class, laptop::sync);
        serverAnswers(laptop, id -> null);
        laptop.freeBytes.set(2L * BIG - 1);

        FolderSync.Outcome outcome = laptop.sync();

        assertFalse(outcome.pausedForSpace());
        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void anUnfinishedDownloadSurvivesAPauseForSpace() throws Exception {
        sendFromPc("world.sav", content(1, BIG));
        int chunks = chunksOf("world.sav").size();
        serverAnswers(laptop, cutOffAfter(2));
        assertThrows(StatusRuntimeException.class, laptop::sync);
        laptop.freeBytes.set(10);
        assertTrue(laptop.sync().pausedForSpace());
        laptop.freeBytes.set(Long.MAX_VALUE);
        askedServer.clear();
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertEquals(chunks - 2, askedServer.size());
    }

    @Test
    void theChunksOfAFileTheServerCannotCompleteAreKept() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        String missing = chunksOf("world.sav").getFirst();
        serverAnswers(laptop, id -> id.equals(missing) ? notOnServer() : null);
        assertTrue(laptop.sync().serverCopyIncomplete());
        askedServer.clear();
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
        assertEquals(List.of(missing), List.copyOf(askedServer));
    }

    @Test
    void theChunksOfAnUnfinishedDownloadCanBeFetchedFromThisDevice() throws Exception {
        sendFromPc("world.sav", content(1, BIG));
        List<String> chunks = chunksOf("world.sav");
        String missing = chunks.getFirst();
        serverAnswers(laptop, id -> id.equals(missing) ? notOnServer() : null);
        HeldChunks held = new HeldChunks(() -> { });

        laptop.sync.sync(laptop.folder, QUIET, held);

        Set<String> expected = new HashSet<>(chunks);
        expected.remove(missing);
        assertEquals(expected, held.held(chunks));
    }

    @Test
    void theChunksOfAnUnfinishedDownloadAreRemovedWhenTheFileIsNoLongerWanted() throws Exception {
        // Deletions are sent and applied only in a folder that has its marker file.
        Files.writeString(pc.file(".nodefilesync-folder-id"), FOLDER_ID);
        Files.writeString(laptop.file(".nodefilesync-folder-id"), FOLDER_ID);
        sendFromPc("world.sav", content(1, BIG));
        List<String> chunks = chunksOf("world.sav");
        serverAnswers(laptop, cutOffAfter(2));
        HeldChunks held = new HeldChunks(() -> { });
        assertThrows(StatusRuntimeException.class, () -> laptop.sync.sync(laptop.folder, QUIET, held));
        assertEquals(2, held.held(chunks).size());
        Files.delete(pc.file("world.sav"));
        pc.sync();
        serverAnswers(laptop, id -> null);

        laptop.sync.sync(laptop.folder, QUIET, held);

        assertEquals(Set.of(), held.held(chunks));
        Path temp = laptop.state;
        assertEquals(List.of(), namesUnder(temp).stream().filter(n -> n.contains("chunk-")).toList());
    }

    @Test
    void progressIsToldOnlyFromTheSyncingThread() throws Exception {
        sendFromPc("world.sav", content(1, BIG));
        Thread syncing = Thread.currentThread();
        AtomicBoolean elsewhere = new AtomicBoolean();

        laptop.sync.sync(laptop.folder, (done, total) -> {
            if (Thread.currentThread() != syncing) {
                elsewhere.set(true);
            }
        });

        assertFalse(elsewhere.get());
    }
}
