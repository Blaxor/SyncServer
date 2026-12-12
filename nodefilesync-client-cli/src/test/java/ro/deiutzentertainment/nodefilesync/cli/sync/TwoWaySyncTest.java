package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.ManagedChannel;
import io.grpc.MethodDescriptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TwoWaySyncTest {

    private static final String FOLDER_ID = "6a1f0c34-5b7e-4d2a-9c11-0e4b7d2f8a90";
    private static final long TEN_MINUTES = Duration.ofMinutes(10).toMillis();
    private static final FolderSync.Progress QUIET = (done, total) -> { };

    @TempDir
    Path tmp;

    private TestSyncServer server;
    private ManagedChannel pcChannel;
    private ManagedChannel laptopChannel;
    private Path pcDir;
    private Path laptopDir;
    private FolderRecord pcFolder;
    private FolderRecord laptopFolder;
    private FolderSync pc;
    private FolderSync laptop;
    private final AtomicLong laptopFreeBytes = new AtomicLong(Long.MAX_VALUE);

    @BeforeEach
    void setUp() throws Exception {
        server = new TestSyncServer(tmp.resolve("server"));
        pcChannel = server.channel();
        laptopChannel = server.channel();
        pcDir = Files.createDirectories(tmp.resolve("pc/Docs"));
        laptopDir = Files.createDirectories(tmp.resolve("laptop/Docs"));
        pcFolder = new FolderRecord(FOLDER_ID, "Docs", pcDir, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY);
        laptopFolder = new FolderRecord(FOLDER_ID, "Docs", laptopDir, List.of(), true,
                FolderRecord.DEFAULT_SEND_DELAY);
        pc = new FolderSync(pcChannel, server.enroll("pc"), tmp.resolve("pc-state"));
        laptop = laptopWithClock("laptop", Clock.systemUTC());
    }

    private FolderSync laptopWithClock(String name, Clock clock) {
        return new FolderSync(laptopChannel, server.enroll(name), tmp.resolve("laptop-state"), clock,
                p -> laptopFreeBytes.get());
    }

    @AfterEach
    void tearDown() {
        pcChannel.shutdownNow();
        laptopChannel.shutdownNow();
        server.close();
    }

    private static void write(Path file, String text, long mtime) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.fromMillis(mtime));
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    @Test
    void pcAndLaptopConvergeOnAddsAndEdits() throws Exception {
        write(pcDir.resolve("pc.txt"), "from pc", now() - 5000);
        write(laptopDir.resolve("sub/laptop.txt"), "from laptop", now() - 5000);

        pc.sync(pcFolder, QUIET);
        FolderSync.Outcome l = laptop.sync(laptopFolder, QUIET);
        pc.sync(pcFolder, QUIET);

        assertEquals(1, l.entriesReceived());
        assertEquals("from pc", Files.readString(laptopDir.resolve("pc.txt")));
        assertEquals("from laptop", Files.readString(pcDir.resolve("sub/laptop.txt")));

        write(laptopDir.resolve("pc.txt"), "edited on laptop", now() - 1000);
        laptop.sync(laptopFolder, QUIET);
        FolderSync.Outcome p = pc.sync(pcFolder, QUIET);

        assertEquals("edited on laptop", Files.readString(pcDir.resolve("pc.txt")));
        assertEquals(1, p.entriesReceived());
        assertEquals(0, p.entriesSent());
        FolderSync.Outcome again = pc.sync(pcFolder, QUIET);
        assertEquals(0, again.entriesReceived());
        assertEquals(0, again.entriesSent());
    }

    @Test
    void downloadedTimeIsShiftedIntoTheReceivingDevicesClock() throws Exception {
        laptop = laptopWithClock("fast-laptop", Clock.offset(Clock.systemUTC(), Duration.ofMillis(TEN_MINUTES)));
        long mtime = now() - 60_000;
        write(pcDir.resolve("a.txt"), "a", mtime);
        pc.sync(pcFolder, QUIET);

        FolderSync.Outcome o = laptop.sync(laptopFolder, QUIET);

        long got = Files.getLastModifiedTime(laptopDir.resolve("a.txt")).toMillis();
        assertTrue(Math.abs(got - (mtime + TEN_MINUTES)) < 5000, "mtime " + got);
        assertTrue(o.clockWarning());
        assertTrue(Math.abs(o.clockOffsetMillis() - TEN_MINUTES) < 5000);
    }

    @Test
    void newestWinsUsingTimesCorrectedForTheClockOffset() throws Exception {
        laptop = laptopWithClock("fast-laptop", Clock.offset(Clock.systemUTC(), Duration.ofMillis(TEN_MINUTES)));
        write(pcDir.resolve("a.txt"), "v0", now() - 600_000);
        pc.sync(pcFolder, QUIET);
        laptop.sync(laptopFolder, QUIET);

        write(pcDir.resolve("a.txt"), "pc edit", now() - 60_000);
        pc.sync(pcFolder, QUIET);
        // Laptop's own clock says this edit is newer, but corrected it is two minutes old.
        write(laptopDir.resolve("a.txt"), "laptop edit", now() + TEN_MINUTES - 120_000);
        laptop.sync(laptopFolder, QUIET);

        assertEquals("pc edit", Files.readString(laptopDir.resolve("a.txt")));
        assertEquals("pc edit", Files.readString(server.files.resolve("Docs/a.txt")));
    }

    @Test
    void stalePushPullsMergesAndPushesAgain() throws Exception {
        write(laptopDir.resolve("laptop.txt"), "l", now() - 5000);
        write(pcDir.resolve("pc.txt"), "p", now() - 5000);
        pc.sync(pcFolder, QUIET);
        write(pcDir.resolve("pc2.txt"), "p2", now() - 5000);
        AtomicBoolean done = new AtomicBoolean();
        ClientInterceptor laptopFirst = new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                if (method.equals(SyncServiceGrpc.getPushMethod()) && done.compareAndSet(false, true)) {
                    try {
                        laptop.sync(laptopFolder, QUIET);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
                return next.newCall(method, options);
            }
        };
        FolderSync racing = new FolderSync(ClientInterceptors.intercept(pcChannel, laptopFirst),
                server.enroll("pc2"), tmp.resolve("pc-state"));

        FolderSync.Outcome o = racing.sync(pcFolder, QUIET);

        assertTrue(done.get());
        assertEquals("l", Files.readString(pcDir.resolve("laptop.txt")));
        assertEquals("p2", Files.readString(server.files.resolve("Docs/pc2.txt")));
        assertEquals("l", Files.readString(server.files.resolve("Docs/laptop.txt")));
        assertEquals(1, o.entriesSent());
    }

    @Test
    void entryWhoseNameClashesHereIsSkippedAndNothingIsDeleted() throws Exception {
        write(laptopDir.resolve("Readme.txt"), "laptop", now() - 5000);
        laptop.sync(laptopFolder, QUIET);
        write(pcDir.resolve("README.txt"), "pc", now() - 5000);

        FolderSync.Outcome o = pc.sync(pcFolder, QUIET);

        assertTrue(o.notTaken().stream().map(RefusedEntry::relativePath).toList().contains("Readme.txt"),
                o.notTaken().toString());
        assertEquals("pc", Files.readString(pcDir.resolve("README.txt")));
        assertEquals("laptop", Files.readString(server.files.resolve("Docs/Readme.txt")));
    }

    @Test
    void lockedFileIsNotReadyAndLeftAlone() throws Exception {
        write(laptopDir.resolve("x.txt"), "laptop", now() + 5000);
        laptop.sync(laptopFolder, QUIET);
        Path locked = pcDir.resolve("x.txt");
        write(locked, "pc", now() - 5000);
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("---------"));

        FolderSync.Outcome o = pc.sync(pcFolder, QUIET);

        assertEquals(List.of("x.txt"), o.notReady());
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rw-------"));
        assertEquals("pc", Files.readString(locked));
    }

    @Test
    void unexcludedEntriesAreDownloadedOrSettledByNewestWins() throws Exception {
        write(laptopDir.resolve("a.log"), "laptop a", now() - 5000);
        write(laptopDir.resolve("b.log"), "laptop b", now() - 5000);
        laptop.sync(laptopFolder, QUIET);
        write(pcDir.resolve("b.log"), "old pc b", now() - 600_000);
        FolderRecord excluding = new FolderRecord(FOLDER_ID, "Docs", pcDir, List.of("*.log"), true,
                FolderRecord.DEFAULT_SEND_DELAY);
        pc.sync(excluding, QUIET);
        assertFalse(Files.exists(pcDir.resolve("a.log")));

        FolderSync.Outcome o = pc.sync(pcFolder, QUIET);

        assertEquals(2, o.entriesReceived());
        assertEquals("laptop a", Files.readString(pcDir.resolve("a.log")));
        assertEquals("laptop b", Files.readString(pcDir.resolve("b.log")));
    }

    @Test
    void localDeleteIsSentAndNotRestoredBySyncingAgain() throws Exception {
        Files.writeString(laptopDir.resolve(".nodefilesync-folder-id"), FOLDER_ID);
        write(pcDir.resolve("a.txt"), "v1", now() - 60_000);
        pc.sync(pcFolder, QUIET);
        laptop.sync(laptopFolder, QUIET);
        Files.delete(laptopDir.resolve("a.txt"));

        FolderSync.Outcome o = laptop.sync(laptopFolder, QUIET);
        assertEquals(1, o.deletionsSent());
        assertEquals(0, o.entriesReceived());
        assertFalse(Files.exists(laptopDir.resolve("a.txt")));
        assertFalse(Files.exists(server.files.resolve("Docs/a.txt")));

        FolderSync.Outcome again = laptop.sync(laptopFolder, QUIET);
        assertEquals(0, again.entriesReceived());
        assertFalse(Files.exists(laptopDir.resolve("a.txt")));
    }

    @Test
    void fullDiskPausesTheDownloadAndTheNextSyncFinishesIt() throws Exception {
        write(pcDir.resolve("a.txt"), "aaaa", now() - 5000);
        pc.sync(pcFolder, QUIET);
        laptopFreeBytes.set(3);

        FolderSync.Outcome paused = laptop.sync(laptopFolder, QUIET);
        assertTrue(paused.pausedForSpace());
        assertFalse(Files.exists(laptopDir.resolve("a.txt")));

        laptopFreeBytes.set(Long.MAX_VALUE);
        FolderSync.Outcome o = laptop.sync(laptopFolder, QUIET);
        assertFalse(o.pausedForSpace());
        assertEquals("aaaa", Files.readString(laptopDir.resolve("a.txt")));
    }

    @Test
    void replaceBlockedByAnOpenFileWaitsAndIsDoneOnTheNextSync() throws Exception {
        write(pcDir.resolve("sub/a.txt"), "v1", now() - 60_000);
        pc.sync(pcFolder, QUIET);
        laptop.sync(laptopFolder, QUIET);
        write(pcDir.resolve("sub/a.txt"), "v2", now() - 1000);
        pc.sync(pcFolder, QUIET);
        Path sub = laptopDir.resolve("sub");
        Files.setPosixFilePermissions(sub, PosixFilePermissions.fromString("r-xr-xr-x"));

        FolderSync.Outcome blocked = laptop.sync(laptopFolder, QUIET);
        Files.setPosixFilePermissions(sub, PosixFilePermissions.fromString("rwxr-xr-x"));

        assertEquals(List.of("sub/a.txt"), blocked.waiting());
        assertEquals("v1", Files.readString(sub.resolve("a.txt")));
        FolderSync.Outcome o = laptop.sync(laptopFolder, QUIET);
        assertEquals(List.of(), o.waiting());
        assertEquals(1, o.entriesReceived());
        assertEquals("v2", Files.readString(sub.resolve("a.txt")));
    }

    @Test
    void waitingReplaceIsDroppedWhenTheLocalFileChanged() throws Exception {
        write(pcDir.resolve("sub/a.txt"), "v1", now() - 60_000);
        pc.sync(pcFolder, QUIET);
        laptop.sync(laptopFolder, QUIET);
        write(pcDir.resolve("sub/a.txt"), "v2", now() - 30_000);
        pc.sync(pcFolder, QUIET);
        Path sub = laptopDir.resolve("sub");
        Files.setPosixFilePermissions(sub, PosixFilePermissions.fromString("r-xr-xr-x"));
        laptop.sync(laptopFolder, QUIET);
        Files.writeString(sub.resolve("a.txt"), "laptop edit, newer");
        Files.setPosixFilePermissions(sub, PosixFilePermissions.fromString("rwxr-xr-x"));

        FolderSync.Outcome o = laptop.sync(laptopFolder, QUIET);

        assertEquals(List.of(), o.waiting());
        assertEquals("laptop edit, newer", Files.readString(sub.resolve("a.txt")));
        assertEquals("laptop edit, newer", Files.readString(server.files.resolve("Docs/sub/a.txt")));
    }
}
