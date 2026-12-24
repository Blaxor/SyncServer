package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFileException;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Server state and index files: corruption, missing files, unusual paths and concurrent use. */
class SyncthingLessonsServerStateTest {

    @TempDir
    Path tmp;

    private Path stateRoot;
    private Path files;
    private ServerState state;
    private ServerIndex index;
    private String folderId;
    private Path share;

    @BeforeEach
    void setUp() throws IOException {
        stateRoot = tmp.resolve("state");
        files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(stateRoot);
        ShareJoiner joiner = new ShareJoiner(state, new ServerFolderPathRules(files, stateRoot, Set.of()), new AlertLog());
        folderId = joiner.join("Saves", "pc").folderId();
        share = files.resolve("Saves");
        Files.writeString(share.resolve("a.txt"), "alpha");
        index = new ServerIndex(state);
    }

    private static List<String> paths(TMetadata m) {
        return m.getFilesList().stream().map(Coordinator::relativePath).toList();
    }

    private TMetadata readStored() throws Exception {
        return TMetadata.parseFrom(Files.readAllBytes(state.indexFile(folderId)));
    }

    @Test
    void everyKindOfDamagedIndexFileIsRebuiltFromTheFiles() throws Exception {
        index.loadOrRebuild(folderId);
        byte[] good = Files.readAllBytes(state.indexFile(folderId));
        byte[][] damaged = {
                Arrays.copyOf(good, good.length - 3),
                {0x0A, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F},
                {0x0A},
                {0x07, 0x07},
                new byte[0],
        };
        for (byte[] bytes : damaged) {
            Files.write(state.indexFile(folderId), bytes);
            assertEquals(List.of("a.txt"), paths(index.loadOrRebuild(folderId)), Arrays.toString(bytes));
            assertEquals(List.of("a.txt"), paths(readStored()));
        }
    }

    @Test
    void aMissingIndexIsRebuiltAndStoredSoLaterLoadsUseIt() throws Exception {
        Files.deleteIfExists(state.indexFile(folderId));
        assertEquals(List.of("a.txt"), paths(index.loadOrRebuild(folderId)));
        Files.writeString(share.resolve("b.txt"), "beta");
        assertEquals(List.of("a.txt"), paths(index.loadOrRebuild(folderId)));
        assertEquals(List.of("a.txt", "b.txt"), paths(index.rescan(folderId)).stream().sorted().toList());
    }

    @Test
    void anUnreadableIndexFileIsRebuilt() throws Exception {
        index.loadOrRebuild(folderId);
        Path file = state.indexFile(folderId);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("---------"));
        try {
            assumeFalse(Files.isReadable(file), "running with rights that ignore file permissions");
            assertEquals(List.of("a.txt"), paths(index.loadOrRebuild(folderId)));
        } finally {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    void anIndexForAnUnknownShareFailsWithAClearError() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> index.loadOrRebuild(UUID.randomUUID().toString()));
        assertTrue(e.getMessage().contains("no share with id"), e.getMessage());
        assertTrue(state.folder(UUID.randomUUID().toString()).isEmpty());
    }

    @Test
    void aRescanDropsEntriesWhoseFilesAreGone() throws Exception {
        index.save(folderId, TestManifests.manifest(
                TestManifests.file("a.txt", "c1"), TestManifests.file("ghost.txt", "c2"),
                TestManifests.dir("ghostdir")));
        assertEquals(3, index.loadOrRebuild(folderId).getFilesCount());

        assertEquals(List.of("a.txt"), paths(index.rescan(folderId)));
        assertEquals(List.of("a.txt"), paths(index.loadOrRebuild(folderId)));
    }

    @Test
    void repeatedLoadsLeaveNoExtraFilesBehind() throws Exception {
        index.loadOrRebuild(folderId);
        List<String> before = listing(state.indexFile(folderId).getParent());
        for (int i = 0; i < 100; i++) {
            index.loadOrRebuild(folderId);
        }
        assertEquals(before, listing(state.indexFile(folderId).getParent()));
    }

    private static List<String> listing(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void readersNeverSeeAPartialIndexWhileItIsReplaced() throws Exception {
        TMetadata small = TestManifests.manifest(TestManifests.file("x1.txt", "c"));
        List<ro.deiutzentertainment.nodefilesync.proto.TFileMetadata> big = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            big.add(TestManifests.file("y" + i + ".txt", "c" + i));
        }
        TMetadata large = TestManifests.manifest(big.toArray(ro.deiutzentertainment.nodefilesync.proto.TFileMetadata[]::new));
        index.save(folderId, small);
        AtomicBoolean stop = new AtomicBoolean();
        try (ExecutorService pool = Executors.newFixedThreadPool(4)) {
            Future<?> writer = pool.submit(() -> {
                for (int i = 0; i < 200; i++) {
                    index.save(folderId, i % 2 == 0 ? large : small);
                }
                stop.set(true);
            });
            List<Future<Integer>> readers = new ArrayList<>();
            for (int r = 0; r < 3; r++) {
                readers.add(pool.submit(() -> {
                    int bad = 0;
                    while (!stop.get()) {
                        int n = index.loadOrRebuild(folderId).getFilesCount();
                        if (n != 1 && n != 500) {
                            bad++;
                        }
                    }
                    return bad;
                }));
            }
            assertTimeoutPreemptively(Duration.ofSeconds(60), () -> writer.get());
            for (Future<Integer> r : readers) {
                assertEquals(0, r.get());
            }
        }
    }

    @Test
    void missingOrEmptySharesFileMeansNoShares() throws Exception {
        Path other = tmp.resolve("fresh");
        ServerState fresh = new ServerState(other);
        assertTrue(fresh.folders().isEmpty());
        assertTrue(fresh.folder("x").isEmpty());
        Files.createDirectories(other);
        Files.write(other.resolve("folders.pb"), new byte[0]);
        assertTrue(fresh.folders().isEmpty());
        assertTrue(fresh.devices(UUID.randomUUID().toString()).getDevicesList().isEmpty());
        assertEquals(0, fresh.manifest(UUID.randomUUID().toString()).getVersion());
    }

    @Test
    void aCorruptSharesFileIsRefusedClearlyAndLeftUntouched() throws Exception {
        byte[] corrupt = {0x0A, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x7F};
        Files.write(stateRoot.resolve("folders.pb"), corrupt);
        assertThrows(UncheckedIOException.class, () -> state.folders());
        assertThrows(UncheckedIOException.class, () -> state.putFolder(
                TServerFolder.newBuilder().setFolderId(UUID.randomUUID().toString()).setName("X").setPath("/x").build()));
        assertArrayEquals(corrupt, Files.readAllBytes(stateRoot.resolve("folders.pb")));
    }

    @Test
    void storingTheSameShareRepeatedlyKeepsOneEntry() {
        TServerFolder folder = state.folder(folderId).orElseThrow();
        for (int i = 0; i < 10; i++) {
            state.putFolder(folder);
        }
        assertEquals(1, state.folders().size());
    }

    @Test
    void joiningTheSameShareAgainAndAgainReusesIt() throws Exception {
        ShareJoiner joiner = new ShareJoiner(state, new ServerFolderPathRules(files, stateRoot, Set.of()), new AlertLog());
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            List<Future<JoinResult>> results = new ArrayList<>();
            for (int i = 0; i < 16; i++) {
                results.add(pool.submit(() -> joiner.join("Saves", "pc", folderId)));
            }
            for (Future<JoinResult> r : results) {
                assertEquals(folderId, r.get().folderId());
            }
        }
        assertEquals(1, state.folders().size());
    }

    @Test
    void folderIdsThatAreNotPlainNamesAreRefused() {
        for (String bad : new String[]{"../x", "a/b", ".."}) {
            assertThrows(IllegalArgumentException.class, () -> state.manifest(bad), bad);
        }
    }

    @Test
    void aStateFolderWithHashSignsAndSpacesStoresEverything() throws Exception {
        Path odd = tmp.resolve("my #state dir");
        ServerState oddState = new ServerState(odd);
        String id = UUID.randomUUID().toString();
        oddState.putFolder(TServerFolder.newBuilder().setFolderId(id).setName("N").setPath("/p").build());
        oddState.putManifest(id, TestManifests.manifest(TestManifests.file("f.txt", "c")));
        assertEquals(1, oddState.folders().size());
        assertEquals(1, oddState.manifest(id).getFilesCount());
    }

    @Test
    void aWriteThatFailsIsReportedAndKeepsTheOldShares() throws Exception {
        TServerFolder before = state.folder(folderId).orElseThrow();
        Files.setPosixFilePermissions(stateRoot, PosixFilePermissions.fromString("r-x------"));
        try {
            assumeFalse(Files.isWritable(stateRoot), "running with rights that ignore folder permissions");
            assertThrows(UncheckedIOException.class, () -> state.putFolder(
                    TServerFolder.newBuilder().setFolderId(UUID.randomUUID().toString()).setName("Other").setPath("/o").build()));
            assertEquals(List.of(before), state.folders());
        } finally {
            Files.setPosixFilePermissions(stateRoot, PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void sharesDevicesIndexAndRescansUsedAtOnceFinishWithoutLockingUp() throws Exception {
        DeviceRegistry registry = new DeviceRegistry(stateRoot, Clock.systemUTC());
        try (ExecutorService pool = Executors.newFixedThreadPool(5)) {
            assertTimeoutPreemptively(Duration.ofSeconds(90), () -> {
                List<Future<?>> work = new ArrayList<>();
                work.add(pool.submit(() -> {
                    for (int i = 0; i < 30; i++) {
                        state.putFolder(TServerFolder.newBuilder().setFolderId(UUID.randomUUID().toString())
                                .setName("S" + i).setPath("/s" + i).build());
                    }
                }));
                work.add(pool.submit(() -> {
                    for (int i = 0; i < 300; i++) {
                        assertNotNull(state.folders());
                        assertNotNull(state.manifest(folderId));
                    }
                }));
                work.add(pool.submit(() -> {
                    for (int i = 0; i < 20; i++) {
                        index.rescan(folderId);
                    }
                }));
                work.add(pool.submit(() -> {
                    for (int i = 0; i < 20; i++) {
                        DeviceRegistry.CreatedToken t = registry.createToken(Duration.ofHours(1));
                        try {
                            registry.enroll(t.token(), "Device" + i);
                        } catch (EnrollmentException e) {
                            throw new AssertionError(e);
                        }
                        registry.devices();
                    }
                }));
                work.add(pool.submit(() -> {
                    for (int i = 0; i < 100; i++) {
                        index.save(folderId, TestManifests.manifest(TestManifests.file("a.txt", "c" + i)));
                        state.putManifest(folderId, TestManifests.manifest(TestManifests.file("a.txt", "c" + i)));
                    }
                }));
                for (Future<?> f : work) {
                    f.get();
                }
            });
        }
        assertEquals(31, state.folders().size());
        assertEquals(20, registry.devices().size());
    }

    @Test
    void readingTheSharesStaysResponsiveWhileALargeShareIsRescanned() throws Exception {
        for (int i = 0; i < 1500; i++) {
            Files.writeString(share.resolve("f" + i + ".txt"), "content " + i);
        }
        AtomicBoolean done = new AtomicBoolean();
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            Future<?> scan = pool.submit(() -> {
                index.rescan(folderId);
                done.set(true);
            });
            long worst = 0;
            while (!done.get()) {
                long start = System.nanoTime();
                state.folders();
                worst = Math.max(worst, System.nanoTime() - start);
            }
            scan.get();
            assertTrue(Duration.ofNanos(worst).toSeconds() < 3, "slowest read " + Duration.ofNanos(worst));
        }
        assertFalse(index.loadOrRebuild(folderId).getFilesList().isEmpty());
    }

    @Test
    void aDamagedShareListIsReportedWithItsNameAndCode() throws IOException {
        Path damaged = stateRoot.resolve("folders.pb");
        Files.write(damaged, new byte[]{(byte) 0xff, (byte) 0xff});

        StateFileException e = assertThrows(StateFileException.class, () -> new ServerState(stateRoot).folders());
        assertEquals(ErrorCode.STATE_FILE_UNREADABLE, e.code());
        assertTrue(e.getMessage().contains(damaged.toString()), e.getMessage());
    }

    @Test
    void aStateFileThatCannotBeWrittenIsReportedWithItsNameAndCode() throws IOException {
        Path blocked = state.indexFile(folderId);
        Files.deleteIfExists(blocked);
        Files.createDirectories(blocked.resolve("not-empty"));

        StateFileException e = assertThrows(StateFileException.class, () -> index.rescan(folderId));
        assertEquals(ErrorCode.STATE_NOT_WRITABLE, e.code());
        assertTrue(e.getMessage().contains(blocked.toString()), e.getMessage());
    }
}
