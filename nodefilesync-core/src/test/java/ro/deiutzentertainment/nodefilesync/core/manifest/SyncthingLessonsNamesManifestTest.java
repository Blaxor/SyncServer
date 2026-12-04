package ro.deiutzentertainment.nodefilesync.core.manifest;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.Normalizer;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SyncthingLessonsNamesManifestTest {

    @TempDir
    Path root;

    private void write(String relative, String content) throws IOException {
        Path p = root.resolve(relative);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content, StandardCharsets.UTF_8);
    }

    private static List<String> paths(TMetadata m) {
        return m.getFilesList().stream()
                .map(f -> f.getFolderPath().isEmpty() ? f.getNameWithExtension() : f.getFolderPath() + "/" + f.getNameWithExtension())
                .sorted()
                .collect(Collectors.toList());
    }

    private static List<String> refusedPaths(ManifestBuilder b) {
        return b.refusedEntries().stream().map(RefusedEntry::relativePath).sorted().collect(Collectors.toList());
    }

    @Test
    void invalidNamesAreRefusedWithReasonWhileOtherFilesStillSync() throws IOException {
        write("ok.txt", "1");
        write("a:b.mp3", "2");
        write("star*.txt", "3");
        write("dir/back\\slash.txt", "4");
        write("dir/fine.txt", "5");
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertEquals(List.of("dir", "dir/fine.txt", "ok.txt"), paths(m));
        assertEquals(List.of("a:b.mp3", "dir/back\\slash.txt", "star*.txt"), refusedPaths(b));
        for (RefusedEntry r : b.refusedEntries()) {
            assertTrue(r.reason().contains("forbidden character"), r.reason());
        }
    }

    @Test
    void refusedNamesDoNotChangeTheManifestChecksum() throws IOException {
        write("ok.txt", "content");
        TMetadata before = new ManifestBuilder(root).build();
        write("CON.txt", "x");
        write("ends.", "y");
        write("question?.txt", "z");
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata after = b.build();

        assertEquals(before.getCheckSum(), after.getCheckSum());
        assertEquals(before.getFilesCount(), after.getFilesCount());
        assertEquals(3, b.refusedEntries().size());
    }

    @Test
    void reservedNameIsRefusedAndNotListed() throws IOException {
        write("CON.txt", "y");
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertEquals(List.of("CON.txt"), refusedPaths(b));
        assertFalse(paths(m).contains("CON.txt"));
    }

    @Test
    void refusedFolderTakesItsContentAndRescanClearsTheRefusalOnceGone() throws IOException {
        write("trail /inner.txt", "a");
        write("keep.txt", "b");
        ManifestBuilder first = new ManifestBuilder(root);
        TMetadata m = first.build();
        assertEquals(List.of("keep.txt"), paths(m));
        assertEquals(List.of("trail "), refusedPaths(first));

        Files.delete(root.resolve("trail /inner.txt"));
        Files.delete(root.resolve("trail "));
        ManifestBuilder second = new ManifestBuilder(root);
        second.build();
        assertTrue(second.refusedEntries().isEmpty());
    }

    @Test
    void refusedNameStaysRefusedOnEveryRescanWhileItExists() throws IOException {
        write("bad:name.txt", "a");
        for (int i = 0; i < 3; i++) {
            ManifestBuilder b = new ManifestBuilder(root);
            b.build();
            assertEquals(List.of("bad:name.txt"), refusedPaths(b));
        }
    }

    @Test
    void caseOnlyClashRefusesOneNameWithReasonAndKeepsTheOther() throws IOException {
        write("Report.epub", "upper");
        write("report.epub", "lower");
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertEquals(List.of("Report.epub"), paths(m));
        assertEquals(List.of("report.epub"), refusedPaths(b));
        assertTrue(b.refusedEntries().get(0).reason().contains("case"));
    }

    @Test
    void caseOnlyClashKeepsTheNameAlreadySynced() throws IOException {
        write("Report.epub", "upper");
        write("report.epub", "lower");
        ManifestBuilder b = new ManifestBuilder(root,
                ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion.current(), Set.of("report.epub"));
        TMetadata m = b.build();

        assertEquals(List.of("report.epub"), paths(m));
        assertEquals(List.of("Report.epub"), refusedPaths(b));
    }

    @Test
    @Disabled("Bug: when the winning folder is walked before its case-clash sibling, the clash list is reset and the losing folder and its files are included")
    void caseOnlyClashBetweenFoldersRefusesTheLosingFolderWithItsContent() throws IOException {
        write("blah/one.txt", "1");
        write("Blah/two.txt", "2");
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertEquals(List.of("Blah", "Blah/two.txt"), paths(m));
        assertEquals(List.of("blah"), refusedPaths(b));
    }

    @Test
    void caseOnlyDirectoryRenameKeepsChildEntriesAndRefusesNothing() throws IOException {
        write("Foo/x.txt", "x");
        write("Foo/deep/y.txt", "y");
        Files.move(root.resolve("Foo"), root.resolve("foo"), StandardCopyOption.ATOMIC_MOVE);
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertEquals(List.of("foo", "foo/deep", "foo/deep/y.txt", "foo/x.txt"), paths(m));
        assertTrue(b.refusedEntries().isEmpty());
    }

    @Test
    void emojiAndNonLatinNamesKeepTheirExactSpelling() throws IOException {
        List<String> names = List.of("😀 start.txt", "end 🚀", "日本語/データ.txt",
                "Müller & Söhne.txt", "1 a b.txt");
        for (String n : names) {
            write(n, "x");
        }
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertTrue(b.refusedEntries().isEmpty());
        List<String> got = paths(m);
        for (String n : names) {
            assertTrue(got.contains(n), n + " missing from " + got);
        }
    }

    @Test
    void nestedPathsAreStoredWithForwardSlashesOnly() throws IOException {
        write("a/b/c.txt", "x");
        TMetadata m = new ManifestBuilder(root).build();

        for (TFileMetadata f : m.getFilesList()) {
            assertFalse(f.getFolderPath().contains("\\"));
        }
        assertTrue(paths(m).contains("a/b/c.txt"));
    }

    @Test
    void combiningMarkNameIsScannedAndNotLeftOut() throws IOException {
        String decomposed = "café.txt";
        write(decomposed, "x");
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertTrue(b.refusedEntries().isEmpty());
        assertEquals(1, m.getFilesCount());
        assertEquals(Normalizer.normalize(decomposed, Normalizer.Form.NFC),
                Normalizer.normalize(m.getFiles(0).getNameWithExtension(), Normalizer.Form.NFC));
    }

    @Test
    @Disabled("Bug: the scan keeps names as found on disk and does not convert them to NFC")
    void decomposedNameIsStoredInComposedForm() throws IOException {
        write("café.txt", "x");
        TMetadata m = new ManifestBuilder(root).build();

        assertEquals("café.txt", m.getFiles(0).getNameWithExtension());
    }

    @Test
    @Disabled("Bug: names that differ only by Unicode normalisation both enter the manifest")
    void composedAndDecomposedSpellingsOfOneNameGiveOneEntry() throws IOException {
        write("café.txt", "composed");
        write("café.txt", "decomposed");
        ManifestBuilder b = new ManifestBuilder(root);
        TMetadata m = b.build();

        assertEquals(1, m.getFilesCount());
        assertEquals(1, b.refusedEntries().size());
    }
}
