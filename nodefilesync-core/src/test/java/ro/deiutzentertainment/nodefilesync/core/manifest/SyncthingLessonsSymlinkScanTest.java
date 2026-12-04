package ro.deiutzentertainment.nodefilesync.core.manifest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsSymlinkScanTest {

    @TempDir
    Path tmp;

    private static String path(TFileMetadata f) {
        return f.getFolderPath().isEmpty() ? f.getNameWithExtension() : f.getFolderPath() + "/" + f.getNameWithExtension();
    }

    private static Map<String, TFileMetadata> byPath(TMetadata m) {
        Map<String, TFileMetadata> result = new TreeMap<>();
        m.getFilesList().forEach(f -> result.put(path(f), f));
        return result;
    }

    /** Everything about an entry except its random id. */
    private static Map<String, String> signature(TMetadata m) {
        Map<String, String> result = new TreeMap<>();
        for (TFileMetadata f : m.getFilesList()) {
            result.put(path(f), f.getEntryType() + "|" + f.getSymlinkTarget() + "|" + f.getCheckSum().toStringUtf8()
                    + "|" + f.getSize());
        }
        return result;
    }

    private Path root() throws IOException {
        return Files.createDirectories(tmp.resolve("share"));
    }

    @Test
    void directorySymlinkIsStoredAsLinkAndNotWalked() throws IOException {
        Path root = root();
        Files.createDirectories(root.resolve("real"));
        Files.writeString(root.resolve("real/a.txt"), "a");
        Files.createSymbolicLink(root.resolve("alias"), Path.of("real"));

        Map<String, TFileMetadata> entries = byPath(new ManifestBuilder(root).build());

        assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, entries.get("alias").getEntryType());
        assertEquals("real", entries.get("alias").getSymlinkTarget());
        assertFalse(entries.containsKey("alias/a.txt"), "files behind a directory link must not be listed twice");
        assertEquals(EEntryType.E_ENTRY_TYPE_FILE, entries.get("real/a.txt").getEntryType());
    }

    @Test
    void linkToAncestorTerminatesAndIsNotFollowed() throws IOException {
        Path root = root();
        Files.createDirectories(root.resolve("a/b"));
        Files.writeString(root.resolve("a/b/f.txt"), "x");
        Files.createSymbolicLink(root.resolve("a/b/up"), Path.of("../.."));
        Files.createSymbolicLink(root.resolve("self"), Path.of("."));

        ManifestBuilder builder = new ManifestBuilder(root);
        Map<String, TFileMetadata> entries = byPath(builder.build());

        assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, entries.get("a/b/up").getEntryType());
        assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, entries.get("self").getEntryType());
        assertEquals(5, entries.size(), entries.keySet().toString());
    }

    @Test
    void danglingLinkDoesNotStopTheScan() throws IOException {
        Path root = root();
        Files.writeString(root.resolve("keep.txt"), "k");
        Files.createSymbolicLink(root.resolve("dangling"), Path.of("missing-target"));
        Files.createDirectories(root.resolve("sub"));
        Files.writeString(root.resolve("sub/after.txt"), "z");

        ManifestBuilder builder = new ManifestBuilder(root);
        Map<String, TFileMetadata> entries = byPath(builder.build());

        assertTrue(entries.containsKey("keep.txt"));
        assertTrue(entries.containsKey("sub/after.txt"));
        assertFalse(entries.containsKey("dangling"));
        List<RefusedEntry> refused = builder.refusedEntries();
        assertEquals(1, refused.size());
        assertEquals("dangling", refused.get(0).relativePath());
    }

    @Test
    void repeatedScansOfBrokenLinkKeepOneRefusal() throws IOException {
        Path root = root();
        Files.createSymbolicLink(root.resolve("dangling"), Path.of("nowhere"));
        Files.writeString(root.resolve("f.txt"), "f");
        ManifestBuilder builder = new ManifestBuilder(root);

        for (int i = 0; i < 100; i++) {
            builder.build();
            assertEquals(1, builder.refusedEntries().size());
        }
    }

    @Test
    void linkPointingOutsideTheShareIsSkippedAndNeverFollowed() throws IOException {
        Path root = root();
        Path outside = Files.createDirectories(tmp.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "s");
        Files.createSymbolicLink(root.resolve("escape"), outside);
        Files.createSymbolicLink(root.resolve("escape-file"), outside.resolve("secret.txt"));
        Files.writeString(root.resolve("inside.txt"), "i");

        ManifestBuilder builder = new ManifestBuilder(root);
        Map<String, TFileMetadata> entries = byPath(builder.build());

        assertEquals(List.of("inside.txt"), List.copyOf(entries.keySet()));
        assertEquals(List.of("escape", "escape-file"), builder.skippedLinks().stream().sorted().toList());
    }

    @Test
    void unchangedLinksYieldIdenticalEntriesOnEveryScan() throws IOException {
        Path root = root();
        Files.createDirectories(root.resolve("d"));
        Files.writeString(root.resolve("d/f.txt"), "f");
        Files.createSymbolicLink(root.resolve("d/link"), Path.of("f.txt"));
        Files.createSymbolicLink(root.resolve("dirlink"), Path.of("d"));
        Files.createSymbolicLink(root.resolve("broken"), Path.of("none"));

        Map<String, String> first = signature(new ManifestBuilder(root).build());
        Map<String, String> second = signature(new ManifestBuilder(root).build());

        assertEquals(first, second);
        assertEquals("f.txt", byPath(new ManifestBuilder(root).build()).get("d/link").getSymlinkTarget());
    }

    @Test
    void replacingFolderWithLinkAndBackUpdatesEntriesBothWays() throws IOException {
        Path root = root();
        Path dir = Files.createDirectories(root.resolve("thing"));
        Files.writeString(dir.resolve("child.txt"), "c");
        Files.createDirectories(root.resolve("other"));
        assertEquals(EEntryType.E_ENTRY_TYPE_DIRECTORY, byPath(new ManifestBuilder(root).build()).get("thing").getEntryType());

        Files.delete(dir.resolve("child.txt"));
        Files.delete(dir);
        Files.createSymbolicLink(root.resolve("thing"), Path.of("other"));
        Map<String, TFileMetadata> asLink = byPath(new ManifestBuilder(root).build());
        assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, asLink.get("thing").getEntryType());
        assertFalse(asLink.containsKey("thing/child.txt"));

        Files.delete(root.resolve("thing"));
        Files.createDirectories(root.resolve("thing"));
        Files.writeString(root.resolve("thing/new.txt"), "n");
        Map<String, TFileMetadata> asDir = byPath(new ManifestBuilder(root).build());
        assertEquals(EEntryType.E_ENTRY_TYPE_DIRECTORY, asDir.get("thing").getEntryType());
        assertTrue(asDir.containsKey("thing/new.txt"));
    }

    @Test
    void replacingFileWithLinkAndBackUpdatesEntryType() throws IOException {
        Path root = root();
        Files.writeString(root.resolve("target.txt"), "t");
        Files.writeString(root.resolve("item"), "first");
        assertEquals(EEntryType.E_ENTRY_TYPE_FILE, byPath(new ManifestBuilder(root).build()).get("item").getEntryType());

        Files.delete(root.resolve("item"));
        Files.createSymbolicLink(root.resolve("item"), Path.of("target.txt"));
        TFileMetadata asLink = byPath(new ManifestBuilder(root).build()).get("item");
        assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, asLink.getEntryType());
        assertTrue(asLink.getChunksList().isEmpty());

        Files.delete(root.resolve("item"));
        Files.writeString(root.resolve("item"), "second");
        TFileMetadata asFile = byPath(new ManifestBuilder(root).build()).get("item");
        assertEquals(EEntryType.E_ENTRY_TYPE_FILE, asFile.getEntryType());
        assertEquals("", asFile.getSymlinkTarget());
        assertEquals(6, asFile.getSize());
    }

    @Test
    void shareRootGivenAsLinkIsRefusedWithItsPathNamed() throws IOException {
        Path real = Files.createDirectories(tmp.resolve("real-root"));
        Files.writeString(real.resolve("a.txt"), "a");
        Path link = tmp.resolve("root-link");
        Files.createSymbolicLink(link, real);

        UnreadableRootException e = assertThrows(UnreadableRootException.class, () -> new ManifestBuilder(link).build());

        assertTrue(e.getMessage().contains(link.toString()), e.getMessage());
    }

    @Test
    void brokenShareRootLinkIsRefusedNotTreatedAsEmpty() throws IOException {
        Path link = tmp.resolve("dead-root");
        Files.createSymbolicLink(link, tmp.resolve("gone"));

        UnreadableRootException e = assertThrows(UnreadableRootException.class, () -> new ManifestBuilder(link).build());

        assertNotNull(e.getMessage());
        assertTrue(e.getMessage().contains(link.toString()));
    }
}
