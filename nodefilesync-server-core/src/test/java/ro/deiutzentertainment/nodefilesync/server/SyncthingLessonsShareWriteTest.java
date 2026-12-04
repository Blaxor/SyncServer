package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsShareWriteTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path device;
    private Path files;
    private Path share;
    private ServerState state;
    private ServerFolderPathRules rules;
    private ChunkStore store;
    private ServerIndex index;
    private ShareWriter writer;

    @BeforeEach
    void setUp() throws IOException {
        device = Files.createDirectories(tmp.resolve("device"));
        files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        AlertLog alerts = new AlertLog();
        new ShareJoiner(state, rules, alerts).join("Saves", "pc", FOLDER_ID);
        share = files.resolve("Saves");
        store = new ChunkStore(rules, FreeSpace.DISK);
        index = new ServerIndex(state);
        writer = new ShareWriter(state, index, store, new Coordinator(state), rules, alerts, path -> Long.MAX_VALUE);
    }

    private TMetadata publish() throws IOException {
        TMetadata scanned = new ManifestBuilder(device).build();
        for (TFileMetadata f : scanned.getFilesList()) {
            if (f.getEntryType() != EEntryType.E_ENTRY_TYPE_FILE) {
                continue;
            }
            long offset = 0;
            try (RandomAccessFile in = new RandomAccessFile(device.resolve(Coordinator.relativePath(f)).toFile(), "r")) {
                for (TFileChunkMetadata c : f.getChunksList()) {
                    byte[] bytes = new byte[(int) c.getLength()];
                    in.seek(offset);
                    in.readFully(bytes);
                    offset += c.getLength();
                    store.put(FOLDER_ID, c.getId(), bytes);
                }
            }
        }
        TMetadata next = scanned.toBuilder().setId(FOLDER_ID).setVersion(state.manifest(FOLDER_ID).getVersion() + 1).build();
        state.putManifest(FOLDER_ID, next);
        return next;
    }

    private void retargetLinks(String newTarget) {
        TMetadata m = state.manifest(FOLDER_ID);
        TMetadata.Builder b = m.toBuilder();
        for (int i = 0; i < m.getFilesCount(); i++) {
            if (m.getFiles(i).getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK) {
                b.setFiles(i, m.getFiles(i).toBuilder().setSymlinkTarget(newTarget));
            }
        }
        state.putManifest(FOLDER_ID, b.setVersion(m.getVersion() + 1).build());
    }

    @Test
    void unwritableSubfolderLeavesTheShareIncompleteAndTheRestWrittenThenCompletesOnceFixed() throws IOException {
        Files.createDirectories(device.resolve("locked"));
        Files.writeString(device.resolve("locked/inside.txt"), "inside");
        Files.writeString(device.resolve("free.txt"), "free");
        publish();
        Files.createDirectories(share.resolve("locked"));
        Files.setPosixFilePermissions(share.resolve("locked"), PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            ShareWriter.Result blocked = writer.materialize(FOLDER_ID);

            assertFalse(blocked.complete());
            assertEquals("free", Files.readString(share.resolve("free.txt")));
            assertTrue(Files.notExists(share.resolve("locked/inside.txt")));
        } finally {
            Files.setPosixFilePermissions(share.resolve("locked"), PosixFilePermissions.fromString("rwxr-xr-x"));
        }

        ShareWriter.Result fixed = writer.materialize(FOLDER_ID);

        assertTrue(fixed.complete());
        assertEquals("inside", Files.readString(share.resolve("locked/inside.txt")));
    }

    @Test
    void linkWithTargetOutsideTheShareIsRefusedWhileOtherEntriesAreWritten() throws IOException {
        Files.writeString(device.resolve("target.txt"), "t");
        Files.createSymbolicLink(device.resolve("a-link"), Path.of("target.txt"));
        Files.writeString(device.resolve("z-after.txt"), "after");
        publish();
        retargetLinks("../../outside");

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertFalse(r.complete());
        assertTrue(Files.notExists(share.resolve("a-link"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
        assertEquals("t", Files.readString(share.resolve("target.txt")));
        assertEquals("after", Files.readString(share.resolve("z-after.txt")));
    }

    @Test
    void absoluteLinkTargetIsRefused() throws IOException {
        Files.writeString(device.resolve("target.txt"), "t");
        Files.createSymbolicLink(device.resolve("abs"), Path.of("target.txt"));
        publish();
        retargetLinks(tmp.resolve("device/target.txt").toString());

        writer.materialize(FOLDER_ID);

        assertTrue(Files.notExists(share.resolve("abs"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    void fileUnderAFolderLinkedOutsideTheShareIsNotWritten() throws IOException {
        Files.createDirectories(device.resolve("docs"));
        Files.writeString(device.resolve("docs/report.txt"), "r");
        publish();
        Path outside = Files.createDirectories(tmp.resolve("outside"));
        Files.createSymbolicLink(share.resolve("docs"), outside);

        writer.materialize(FOLDER_ID);

        assertTrue(Files.notExists(outside.resolve("report.txt")));
        try (var s = Files.list(outside)) {
            assertEquals(0, s.count());
        }
    }

    @Test
    void staleFilesInTheAssemblyAreaDoNotBlockTheNextWrite() throws IOException {
        Files.writeString(device.resolve("a.txt"), "aaa");
        publish();
        Path assemble = Files.createDirectories(rules.temporaryDirectory().resolve("assemble").resolve(FOLDER_ID));
        Files.writeString(assemble.resolve("assemble-1.tmp"), "left over");
        Files.writeString(assemble.resolve("chunk-garbage"), "left over");

        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertEquals("aaa", Files.readString(share.resolve("a.txt")));
    }

    @Test
    void writingDoesNotChangeTheShareRootMode() throws IOException {
        Files.setPosixFilePermissions(share, PosixFilePermissions.fromString("rwxr-x---"));
        Files.createDirectories(device.resolve("sub"));
        Files.writeString(device.resolve("sub/a.txt"), "a");
        publish();

        writer.materialize(FOLDER_ID);

        assertEquals(PosixFilePermissions.fromString("rwxr-x---"), Files.getPosixFilePermissions(share));
    }

    @Test
    void createdFoldersAreAlwaysAccessibleToTheirOwner() throws IOException {
        Files.createDirectories(device.resolve("a/b/c"));
        Files.writeString(device.resolve("a/b/c/f.txt"), "f");
        publish();

        writer.materialize(FOLDER_ID);

        for (String dir : List.of("a", "a/b", "a/b/c")) {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(share.resolve(dir));
            assertTrue(perms.containsAll(Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE)), dir);
        }
    }

    @Test
    void foldersCreatedUnderASetgidShareRootInheritTheBit() throws IOException {
        try {
            Files.setAttribute(share, "unix:mode", 02775);
        } catch (IOException | UnsupportedOperationException e) {
            org.junit.jupiter.api.Assumptions.assumeTrue(false, "setgid cannot be set here");
        }
        int rootMode = (Integer) Files.getAttribute(share, "unix:mode");
        org.junit.jupiter.api.Assumptions.assumeTrue((rootMode & 02000) != 0, "setgid cannot be set here");
        Files.createDirectories(device.resolve("one/two"));
        Files.writeString(device.resolve("one/two/f.txt"), "f");
        publish();

        writer.materialize(FOLDER_ID);

        for (String dir : List.of("one", "one/two")) {
            int mode = (Integer) Files.getAttribute(share.resolve(dir), "unix:mode");
            assertTrue((mode & 02000) != 0, dir + " lost the setgid bit");
        }
    }

    @Test
    void markerFileModeFollowsTheProcessUmask() throws IOException {
        Path reference = Files.createFile(tmp.resolve("reference"));

        assertEquals(Files.getPosixFilePermissions(reference),
                Files.getPosixFilePermissions(share.resolve(FolderMarkerFile.FILE_NAME)));
    }

    @Test
    void joiningOnAnUnwritableFilesLocationFailsWithoutRegisteringTheShare() throws IOException {
        Path locked = Files.createDirectories(tmp.resolve("locked-files"));
        ServerState freshState = new ServerState(tmp.resolve("fresh-state"));
        ServerFolderPathRules lockedRules = new ServerFolderPathRules(locked, tmp.resolve("fresh-state"), Set.of());
        Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            UncheckedIOException e = assertThrows(UncheckedIOException.class,
                    () -> new ShareJoiner(freshState, lockedRules, new AlertLog())
                            .join("Games", "pc", "1f8fad5b-d9cb-469f-a165-70867728950e"));

            assertTrue(e.getMessage().contains("locked-files"), e.getMessage());
            assertEquals(List.of(), freshState.folders());
        } finally {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void parallelIndexSavesNeverFailAndLeaveACompleteIndex() throws Exception {
        Files.writeString(device.resolve("a.txt"), "aaa");
        publish();
        writer.materialize(FOLDER_ID);
        TMetadata full = index.loadOrRebuild(FOLDER_ID);
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> done = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            done.add(pool.submit(() -> {
                go.await();
                for (int n = 0; n < 25; n++) {
                    index.save(FOLDER_ID, full);
                }
                return null;
            }));
        }
        go.countDown();
        for (Future<?> f : done) {
            f.get();
        }
        pool.shutdown();

        assertEquals(full.getFilesList(), index.loadOrRebuild(FOLDER_ID).getFilesList());
        try (var s = Files.list(state.indexFile(FOLDER_ID).getParent())) {
            assertTrue(s.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }
    }

    @Test
    void indexRebuildKeepsLinkEntriesAndTheirTargets() throws IOException {
        Files.writeString(device.resolve("target.txt"), "t");
        Files.createSymbolicLink(device.resolve("link"), Path.of("target.txt"));
        publish();
        writer.materialize(FOLDER_ID);

        TMetadata rescanned = index.rescan(FOLDER_ID);
        Files.delete(state.indexFile(FOLDER_ID));
        TMetadata rebuilt = index.loadOrRebuild(FOLDER_ID);

        for (TMetadata m : List.of(rescanned, rebuilt)) {
            TFileMetadata link = m.getFilesList().stream().filter(f -> f.getNameWithExtension().equals("link"))
                    .findFirst().orElseThrow();
            assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, link.getEntryType());
            assertEquals("target.txt", link.getSymlinkTarget());
        }
    }

    @Test
    void parallelUploadsOfTheSameChunkAllSucceed() throws Exception {
        byte[] bytes = "same chunk".getBytes(StandardCharsets.UTF_8);
        String id = ChunkStore.sha256Hex(bytes);
        ExecutorService pool = Executors.newFixedThreadPool(6);
        List<Future<Boolean>> results = new ArrayList<>();
        CountDownLatch go = new CountDownLatch(1);
        for (int i = 0; i < 6; i++) {
            results.add(pool.submit(() -> {
                go.await();
                boolean ok = true;
                for (int n = 0; n < 20; n++) {
                    ok &= store.put(FOLDER_ID, id, bytes);
                }
                return ok;
            }));
        }
        go.countDown();
        for (Future<Boolean> f : results) {
            assertTrue(f.get());
        }
        pool.shutdown();

        assertTrue(store.get(FOLDER_ID, id).isPresent());
    }

    @Disabled("Bug: pruning the chunk store ignores partial upload files left behind by an interrupted upload")
    @Test
    void pruneRemovesPartialUploadFilesLeftByAnInterruptedUpload() throws IOException {
        byte[] bytes = "x".getBytes(StandardCharsets.UTF_8);
        store.put(FOLDER_ID, ChunkStore.sha256Hex(bytes), bytes);
        Path chunkDir = rules.temporaryDirectory().resolve("chunks").resolve(FOLDER_ID);
        Path partial = Files.writeString(chunkDir.resolve("incoming-12345.part"), "half");
        Files.setLastModifiedTime(partial, FileTime.fromMillis(System.currentTimeMillis() - 3_600_000));

        store.prune(FOLDER_ID, Set.of(), Duration.ofMinutes(10));

        assertTrue(Files.notExists(partial));
    }
}
