package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.MethodDescriptor;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsTwoWayTransferTest extends SyncDevicesTestBase {

    private static byte[] bytes(int length, long seed) {
        byte[] b = new byte[length];
        new Random(seed).nextBytes(b);
        return b;
    }

    /** Fails every chunk download after the first one, as a connection dropping mid-file would. */
    private static ClientInterceptor failingAfterFirstDownload(AtomicBoolean active) {
        AtomicInteger downloads = new AtomicInteger();
        return new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                if (active.get() && method.equals(SyncServiceGrpc.getDownloadChunkMethod())
                        && downloads.incrementAndGet() > 1) {
                    throw new IllegalStateException("connection lost");
                }
                return next.newCall(method, options);
            }
        };
    }

    @Test
    void aPullCutOffMidFileLeavesNoPartialFileAndTheNextSyncFinishesWithoutARescan() throws Exception {
        Files.write(pc.file("big.bin"), bytes(6_000_000, 1));
        pc.sync();
        AtomicBoolean cut = new AtomicBoolean(true);
        FolderSync flaky = new FolderSync(ClientInterceptors.intercept(laptop.channel, failingAfterFirstDownload(cut)),
                server.enroll("laptop2"), laptop.state);
        long versionBefore = serverVersion();

        assertThrows(IllegalStateException.class, () -> flaky.sync(laptop.folder, QUIET));
        assertFalse(Files.exists(laptop.file("big.bin")));
        assertEquals(List.of(), laptop.names());
        assertEquals(versionBefore, serverVersion());
        cut.set(false);
        FolderSync.Outcome o = flaky.sync(laptop.folder, QUIET);

        assertEquals(1, o.entriesReceived());
        assertArrayEquals(Files.readAllBytes(pc.file("big.bin")), Files.readAllBytes(laptop.file("big.bin")));
        assertEquals(0, o.entriesSent());
        assertEquals(versionBefore, serverVersion());
    }

    @Test
    void aServerFileEditedBetweenTheManifestAndTheDownloadIsReportedIncompleteNotFatal() throws Exception {
        write(pc.file("a.txt"), "original", now() - 60_000);
        write(pc.file("b.txt"), "other", now() - 60_000);
        pc.sync();
        AtomicBoolean edited = new AtomicBoolean();
        FolderSync racing = new FolderSync(ClientInterceptors.intercept(laptop.channel, beforeCall(
                SyncServiceGrpc.getDownloadChunkMethod(), edited, () -> Files.writeString(onServer("a.txt"),
                        "edited on the server disk"))), server.enroll("laptop2"), laptop.state);

        FolderSync.Outcome o = racing.sync(laptop.folder, QUIET);

        assertTrue(edited.get());
        assertTrue(o.serverCopyIncomplete());
        assertFalse(Files.exists(laptop.file("a.txt")) && !laptop.read("a.txt").equals("original"));
        assertEquals("other", laptop.read("b.txt"));
    }

    @Test
    void aServerThatGoesAwayMidPullFailsTheSyncCleanlyAndTheNextSyncAfterItReturnsFinishes() throws Exception {
        write(pc.file("a.txt"), "one", now() - 60_000);
        pc.sync();
        long idBefore = serverVersion();
        server.close();

        assertThrows(StatusRuntimeException.class, () -> laptop.sync());
        assertEquals(List.of(), laptop.names());
        try (TestSyncServer back = new TestSyncServer(tmp.resolve("server"))) {
            var channel = back.channel();
            try {
                FolderSync again = new FolderSync(channel, laptop.credentials, laptop.state);
                FolderSync.Outcome o = again.sync(laptop.folder, QUIET);

                assertEquals(1, o.entriesReceived());
                assertEquals("one", laptop.read("a.txt"));
                assertEquals(idBefore, again.manifest(FOLDER_ID).getManifest().getVersion());
            } finally {
                channel.shutdownNow();
            }
        }
    }

    @Test
    void aLargeFileInANestedFolderSyncsFullyInBothDirections() throws Exception {
        Files.createDirectories(pc.file("outer/inner"));
        Files.write(pc.file("outer/inner/big.bin"), bytes(5_000_000, 7));
        Files.createDirectories(laptop.file("outer/inner"));
        Files.write(laptop.file("outer/inner/back.bin"), bytes(4_500_000, 8));
        pc.sync();
        laptop.sync();
        pc.sync();

        assertArrayEquals(Files.readAllBytes(pc.file("outer/inner/big.bin")),
                Files.readAllBytes(laptop.file("outer/inner/big.bin")));
        assertArrayEquals(Files.readAllBytes(laptop.file("outer/inner/back.bin")),
                Files.readAllBytes(pc.file("outer/inner/back.bin")));
    }

    @Test
    void twoDevicesPullingTheSameFolderAtTheSameTimeBothFinish() throws Exception {
        Device tablet = third();
        for (int i = 0; i < 6; i++) {
            Files.write(pc.file("f" + i + ".bin"), bytes(700_000, i));
        }
        pc.sync();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<FolderSync.Outcome> a = pool.submit(() -> laptop.sync());
            Future<FolderSync.Outcome> b = pool.submit(() -> tablet.sync());

            assertEquals(6, a.get().entriesReceived());
            assertEquals(6, b.get().entriesReceived());
        } finally {
            pool.shutdownNow();
        }
        for (int i = 0; i < 6; i++) {
            assertArrayEquals(bytes(700_000, i), Files.readAllBytes(tablet.file("f" + i + ".bin")));
        }
    }

    @Test
    void aSecondSyncAfterEverythingMatchesChangesNothingAndLeavesTheServerVersionAlone() throws Exception {
        write(pc.file("a.txt"), "a", now() - 60_000);
        write(pc.file("deep/er/b.txt"), "b", now() - 60_000);
        Files.createDirectories(pc.file("empty"));
        pc.sync();
        laptop.sync();
        pc.sync();
        long version = serverVersion();

        for (Device d : List.of(laptop, pc, laptop)) {
            FolderSync.Outcome o = d.sync();
            assertEquals(0, o.entriesSent(), d.name);
            assertEquals(0, o.entriesReceived(), d.name);
            assertEquals(List.of(), o.notReady(), d.name);
            assertEquals(List.of(), o.waiting(), d.name);
        }
        assertEquals(version, serverVersion());
    }

    @Test
    void aPullPausedForSpaceIsNeverReportedAsReceived() throws Exception {
        write(pc.file("a.txt"), "aaaa", now() - 60_000);
        write(pc.file("b.txt"), "bbbb", now() - 60_000);
        pc.sync();
        laptop.freeBytes.set(1);

        FolderSync.Outcome o = laptop.sync();

        assertTrue(o.pausedForSpace());
        assertEquals(0, o.entriesReceived());
        assertEquals(List.of(), laptop.names());
    }

    @Test
    void afterAPullTheFolderMatchesTheServerManifestByContent() throws Exception {
        write(pc.file("a.txt"), "a", now() - 60_000);
        Files.write(pc.file("big.bin"), bytes(3_000_000, 3));
        write(pc.file("sub/c.txt"), "c", now() - 60_000);
        Files.createDirectories(pc.file("empty"));
        pc.sync();

        laptop.sync();

        Map<String, String> expected = checksums(pc.sync.manifest(FOLDER_ID).getManifest().getFilesList());
        Map<String, String> actual = checksums(new ManifestBuilder(laptop.dir).build().getFilesList());
        assertEquals(expected, actual);
        assertEquals(5, actual.size());
    }

    private static Map<String, String> checksums(List<TFileMetadata> files) {
        Map<String, String> m = new TreeMap<>();
        for (TFileMetadata f : files) {
            String path = f.getFolderPath().isEmpty() ? f.getNameWithExtension()
                    : f.getFolderPath() + "/" + f.getNameWithExtension();
            m.put(path, java.util.HexFormat.of().formatHex(f.getCheckSum().toByteArray()) + "/" + f.getEntryType());
        }
        return m;
    }

    @Test
    void aSyncedFileKeepsItsSourceModificationTime() throws Exception {
        long mtime = now() - 3_600_000;
        write(pc.file("a.txt"), "a", mtime);
        pc.sync();

        laptop.sync();

        assertTrue(Math.abs(mtime - Files.getLastModifiedTime(laptop.file("a.txt")).toMillis()) < 100);
    }

    @Test
    void aFileDatedHoursAheadIsStillSynced() throws Exception {
        write(pc.file("future.txt"), "from the future", now() + Duration.ofHours(5).toMillis());
        pc.sync();

        FolderSync.Outcome o = laptop.sync();

        assertEquals("from the future", laptop.read("future.txt"));
        assertEquals(1, o.entriesReceived());
    }

    @Test
    void aDeviceFiveHoursAheadIsWarnedAndItsFilesStillSync() throws Exception {
        Device fast = device("fast", ahead(Duration.ofHours(5)));
        write(fast.file("a.txt"), "from the fast device", now() + Duration.ofHours(5).toMillis() - 1000);

        FolderSync.Outcome o = fast.sync();
        laptop.sync();

        assertTrue(o.clockWarning());
        assertEquals("from the fast device", laptop.read("a.txt"));
        assertTrue(Math.abs(Files.getLastModifiedTime(laptop.file("a.txt")).toMillis() - (now() - 1000)) < 10_000);
    }

    @Test
    void aDeviceBehindTheServerIsWarnedAndOrderedByCorrectedTime() throws Exception {
        Device slow = device("slow", Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-10)));
        write(pc.file("a.txt"), "v0", now() - 600_000);
        pc.sync();
        slow.sync();
        write(pc.file("a.txt"), "pc edit", now() - 120_000);
        pc.sync();
        // The slow device's clock says this edit is older, but corrected it is newer than the pc edit.
        write(slow.file("a.txt"), "slow edit", now() - Duration.ofMinutes(10).toMillis() - 40_000);

        FolderSync.Outcome o = slow.sync();

        assertTrue(o.clockWarning());
        assertTrue(o.clockOffsetMillis() < 0);
        assertEquals("slow edit", Files.readString(onServer("a.txt")));
    }

    @Test
    void everySkippedItemCarriesItsOwnReason() throws Exception {
        write(pc.file("Readme.txt"), "pc", now() - 60_000);
        pc.sync();
        write(laptop.file("README.txt"), "laptop", now() - 60_000);

        FolderSync.Outcome o = laptop.sync();

        assertEquals(1, o.notTaken().size());
        assertEquals("Readme.txt", o.notTaken().getFirst().relativePath());
        assertFalse(o.notTaken().getFirst().reason().isBlank());
    }

    @Test
    void aServerChangeWhileTheDownloadRunsDoesNotBreakTheSync() throws Exception {
        write(pc.file("a.txt"), "one", now() - 60_000);
        pc.sync();
        AtomicBoolean pushed = new AtomicBoolean();
        FolderSync racing = new FolderSync(ClientInterceptors.intercept(laptop.channel, beforeCall(
                SyncServiceGrpc.getDownloadChunkMethod(), pushed, () -> {
                    write(pc.file("later.txt"), "added meanwhile", now() - 1000);
                    pc.sync();
                })), server.enroll("laptop2"), laptop.state);

        racing.sync(laptop.folder, QUIET);
        FolderSync.Outcome o = racing.sync(laptop.folder, QUIET);

        assertTrue(pushed.get());
        assertEquals("one", laptop.read("a.txt"));
        assertEquals("added meanwhile", laptop.read("later.txt"));
        assertEquals(0, o.entriesSent());
    }
}
