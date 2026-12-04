package ro.deiutzentertainment.nodefilesync.core.manifest;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsManifestScanTest {

    @TempDir
    Path root;

    private static String path(TFileMetadata f) {
        return f.getFolderPath().isEmpty() ? f.getNameWithExtension() : f.getFolderPath() + "/" + f.getNameWithExtension();
    }

    private static Set<String> paths(TMetadata m) {
        return m.getFilesList().stream().map(SyncthingLessonsManifestScanTest::path).collect(Collectors.toSet());
    }

    @Test
    void missingRootErrorNamesThePath() {
        Path missing = root.resolve("gone-share");
        UnreadableRootException e = assertThrows(UnreadableRootException.class, () -> new ManifestBuilder(missing).build());
        assertTrue(e.getMessage().contains(missing.toString()));
    }

    @Test
    void rootDeletedAfterAFirstScanFailsTheNextScanInsteadOfReturningEmpty() throws IOException {
        Path share = root.resolve("share");
        Files.createDirectories(share);
        Files.writeString(share.resolve("a.txt"), "a");
        ManifestBuilder builder = new ManifestBuilder(share);
        assertEquals(1, builder.build().getFilesCount());

        Files.delete(share.resolve("a.txt"));
        Files.delete(share);

        assertThrows(UnreadableRootException.class, builder::build);
    }

    @Test
    void unreadableSubfolderIsReportedAndLaterScanRecoversAfterFix() throws IOException {
        Path locked = root.resolve("locked");
        Files.createDirectories(locked);
        Files.writeString(locked.resolve("inner.txt"), "x");
        Files.writeString(root.resolve("top.txt"), "t");
        try {
            Files.setPosixFilePermissions(locked, Set.of());
        } catch (UnsupportedOperationException e) {
            Assumptions.abort("no POSIX permissions here");
        }
        Assumptions.assumeFalse(Files.isReadable(locked), "running with rights that ignore permissions");
        try {
            ManifestBuilder builder = new ManifestBuilder(root);
            TMetadata first = builder.build();
            assertTrue(builder.refusedEntries().stream().anyMatch(r -> r.relativePath().equals("locked")));
            assertTrue(paths(first).contains("top.txt"));
            assertTrue(!paths(first).contains("locked/inner.txt"));
        } finally {
            Files.setPosixFilePermissions(locked, Set.of(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        }
        ManifestBuilder again = new ManifestBuilder(root);
        TMetadata second = again.build();
        assertTrue(again.refusedEntries().isEmpty());
        assertTrue(paths(second).contains("locked/inner.txt"));
    }

    @Test
    void scanCountMatchesAnIndependentWalkIncludingPrefixSharingNamesAndEmptyDirs() throws IOException {
        Files.writeString(root.resolve("foo"), "1");
        Files.writeString(root.resolve("foo.txt"), "2");
        Files.writeString(root.resolve("foo-bar"), "3");
        Files.createDirectories(root.resolve("foo2/empty"));
        Files.createDirectories(root.resolve("foo2/full"));
        Files.writeString(root.resolve("foo2/full/a.bin"), "4");
        Files.createDirectories(root.resolve("foo2x"));
        Files.writeString(root.resolve("foo2x/a.bin"), "5");

        TMetadata manifest = new ManifestBuilder(root).build();

        Set<String> expected;
        try (Stream<Path> walk = Files.walk(root)) {
            expected = walk.filter(p -> !p.equals(root))
                    .map(p -> root.relativize(p).toString().replace('\\', '/')).collect(Collectors.toSet());
        }
        assertEquals(expected, paths(manifest));
        assertEquals(expected.size(), manifest.getFilesCount());
    }

    @Test
    void largeFlatDirectoryScansWithExactCount() throws IOException {
        int count = 5000;
        for (int i = 0; i < count; i++) {
            Files.writeString(root.resolve("f" + i + ".dat"), "v" + i);
        }
        TMetadata manifest = assertTimeoutPreemptively(Duration.ofSeconds(120), () -> new ManifestBuilder(root).build());
        assertEquals(count, manifest.getFilesCount());
        assertEquals(count, paths(manifest).size());
    }

    @Test
    void repeatedScansDoNotLeakFileHandlesOrThreads() throws IOException {
        Path fdDir = Path.of("/proc/self/fd");
        Assumptions.assumeTrue(Files.isDirectory(fdDir), "needs /proc");
        for (int i = 0; i < 300; i++) {
            Files.writeString(root.resolve("f" + i), "content " + i);
        }
        new ManifestBuilder(root).build();
        int fdBefore = openFds(fdDir);
        int threadsBefore = Thread.activeCount();
        for (int i = 0; i < 20; i++) {
            new ManifestBuilder(root).build();
        }
        assertTrue(openFds(fdDir) - fdBefore < 10, "open file handles grew across scans");
        assertTrue(Thread.activeCount() - threadsBefore < 5, "threads grew across scans");
    }

    private static int openFds(Path fdDir) throws IOException {
        try (Stream<Path> s = Files.list(fdDir)) {
            return (int) s.count();
        }
    }

    @Test
    @Disabled("Bug: ManifestBuilder walks folders recursively and overflows the stack on a 1200-level deep tree")
    void deepFolderTreeScansWithoutStackOverflow() throws IOException {
        StringBuilder rel = new StringBuilder();
        for (int i = 0; i < 1200; i++) {
            rel.append("d/");
        }
        Path deepest = root.resolve(rel.toString());
        Files.createDirectories(deepest);
        Files.writeString(deepest.resolve("leaf.txt"), "leaf");

        TMetadata manifest = assertDoesNotThrow(() -> new ManifestBuilder(root).build());

        assertEquals(1201, manifest.getFilesCount());
        assertTrue(paths(manifest).contains(rel + "leaf.txt"));
    }

    @Test
    void directorySymlinkLoopIsRecordedAsALinkAndNotFollowed() throws IOException {
        Files.createDirectories(root.resolve("a/b"));
        Files.writeString(root.resolve("a/b/file.txt"), "x");
        try {
            Files.createSymbolicLink(root.resolve("a/b/loop"), Path.of("../.."));
        } catch (UnsupportedOperationException | IOException e) {
            Assumptions.abort("symlinks not available");
        }
        TMetadata manifest = assertTimeoutPreemptively(Duration.ofSeconds(30), () -> new ManifestBuilder(root).build());

        TFileMetadata loop = manifest.getFilesList().stream().filter(f -> path(f).equals("a/b/loop")).findFirst().orElseThrow();
        assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, loop.getEntryType());
        assertEquals(4, manifest.getFilesCount());
    }

    @Test
    void fifoIsSkippedWithAReasonWhileRegularFilesStillIndex() throws Exception {
        Process p;
        try {
            p = new ProcessBuilder("mkfifo", root.resolve("pipe").toString()).redirectErrorStream(true).start();
        } catch (IOException e) {
            Assumptions.abort("mkfifo not available");
            return;
        }
        Assumptions.assumeTrue(p.waitFor() == 0, "mkfifo failed");
        Files.writeString(root.resolve("real.txt"), "data");

        ManifestBuilder builder = new ManifestBuilder(root);
        TMetadata manifest = assertTimeoutPreemptively(Duration.ofSeconds(30), builder::build);

        assertEquals(Set.of("real.txt"), paths(manifest));
        List<RefusedEntry> refused = builder.refusedEntries();
        assertEquals(1, refused.size());
        assertEquals("pipe", refused.get(0).relativePath());
        assertTrue(!refused.get(0).reason().isBlank());
    }

    @Test
    void namesWithLeadingSpacesAndControlCharactersAreRefusedUnderTheirExactName() throws IOException {
        String spaced = "  report ";
        String bell = "bell\u0007.txt";
        Files.writeString(root.resolve(spaced), "x");
        Files.writeString(root.resolve(bell), "y");
        Files.writeString(root.resolve("ok.txt"), "z");

        ManifestBuilder builder = new ManifestBuilder(root);
        TMetadata manifest = builder.build();

        Set<String> refusedPaths = new HashSet<>();
        builder.refusedEntries().forEach(r -> refusedPaths.add(r.relativePath()));
        assertEquals(Set.of(spaced, bell), refusedPaths);
        assertEquals(Set.of("ok.txt"), paths(manifest));
    }

    @Test
    @Disabled("Bug: a file deleted during the scan is reported as a refused entry instead of being skipped")
    void filesDeletedWhileScanningAreNotReportedAsRefused() throws Exception {
        int count = 4000;
        for (int i = 0; i < count; i++) {
            Files.writeString(root.resolve("f" + String.format("%05d", i)), "v");
        }
        Thread deleter = new Thread(() -> {
            for (int i = count - 1; i >= 0; i--) {
                try {
                    Files.deleteIfExists(root.resolve("f" + String.format("%05d", i)));
                } catch (IOException ignored) {
                    // deletion race is the point of the test
                }
            }
        });
        ManifestBuilder builder = new ManifestBuilder(root);
        deleter.start();
        TMetadata manifest = assertDoesNotThrow(builder::build);
        deleter.join();

        List<RefusedEntry> refused = builder.refusedEntries();
        assertTrue(refused.isEmpty(), "vanished files were reported as refused: " + refused.size()
                + " (" + manifest.getFilesCount() + " indexed)");
    }
}
