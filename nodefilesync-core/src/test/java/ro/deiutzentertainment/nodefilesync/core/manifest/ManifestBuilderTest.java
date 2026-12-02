package ro.deiutzentertainment.nodefilesync.core.manifest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManifestBuilderTest {

    @TempDir
    Path root;

    @Test
    void missingRootIsAnErrorNotAnEmptyManifest() {
        Path missing = root.resolve("does-not-exist");
        assertThrows(UnreadableRootException.class, () -> new ManifestBuilder(missing).build());
    }

    @Test
    void rootThatIsAFileIsAnError() throws IOException {
        Path notADir = root.resolve("file.txt");
        Files.writeString(notADir, "hello");
        assertThrows(UnreadableRootException.class, () -> new ManifestBuilder(notADir).build());
    }

    @Test
    void unreadableRootIsAnError() throws IOException {
        Path unreadable = root.resolve("locked");
        Files.createDirectory(unreadable);
        Set<PosixFilePermission> none = Set.of();
        try {
            Files.setPosixFilePermissions(unreadable, none);
            assertThrows(UnreadableRootException.class, () -> new ManifestBuilder(unreadable).build());
        } catch (UnsupportedOperationException e) {
            // No POSIX permissions on this filesystem (e.g. Windows) -- nothing to test here.
        } finally {
            Files.setPosixFilePermissions(unreadable, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        }
    }

    @Test
    void emptyFolderProducesAnEmptyManifestNotAnError() {
        TMetadata manifest = new ManifestBuilder(root).build();
        assertEquals(0, manifest.getFilesCount());
    }

    @Test
    void emptySubfoldersAreIncludedAsEntries() throws IOException {
        Files.createDirectory(root.resolve("empty-sub"));
        TMetadata manifest = new ManifestBuilder(root).build();
        assertEquals(1, manifest.getFilesCount());
        TFileMetadata dir = manifest.getFiles(0);
        assertEquals(EEntryType.E_ENTRY_TYPE_DIRECTORY, dir.getEntryType());
        assertEquals("empty-sub", dir.getNameWithExtension());
    }

    @Test
    void regularFileGetsSizeAndModificationTime() throws IOException {
        Path file = root.resolve("save.dat");
        Files.write(file, "game save content".getBytes());
        TMetadata manifest = new ManifestBuilder(root).build();
        TFileMetadata entry = onlyFileEntry(manifest);
        assertEquals(EEntryType.E_ENTRY_TYPE_FILE, entry.getEntryType());
        assertEquals(Files.size(file), entry.getSize());
        assertEquals(Files.getLastModifiedTime(file).toMillis(), entry.getModifiedTimeMillis());
        assertTrue(entry.getChunksCount() >= 1);
    }

    @Test
    void executableBitIsCaptured() throws IOException {
        Path file = root.resolve("run.sh");
        Files.write(file, "#!/bin/sh\necho hi\n".getBytes());
        try {
            Files.setPosixFilePermissions(file, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE));
        } catch (UnsupportedOperationException e) {
            return; // not a POSIX filesystem; nothing to assert
        }
        TMetadata manifest = new ManifestBuilder(root).build();
        assertTrue(onlyFileEntry(manifest).getExecutable());
    }

    @Test
    void manifestChecksumChangesOnlyWhenContentChanges() throws IOException {
        Files.write(root.resolve("a.txt"), "hello".getBytes());
        TMetadata first = new ManifestBuilder(root).build();
        TMetadata second = new ManifestBuilder(root).build();
        assertEquals(first.getCheckSum(), second.getCheckSum());

        Files.write(root.resolve("a.txt"), "hello!".getBytes());
        TMetadata third = new ManifestBuilder(root).build();
        assertFalse(first.getCheckSum().equals(third.getCheckSum()));
    }

    @Test
    void manifestRecordsTheChunkerVersion() {
        TMetadata manifest = new ManifestBuilder(root).build();
        assertEquals(ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion.current().id(),
                manifest.getChunkerVersion());
    }

    @Test
    void symlinkInsideTheFolderIsRecorded() throws IOException {
        Path target = root.resolve("target.txt");
        Files.write(target, "x".getBytes());
        Path link = root.resolve("link.txt");
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException e) {
            return;
        }
        TMetadata manifest = new ManifestBuilder(root).build();
        TFileMetadata linkEntry = manifest.getFilesList().stream()
                .filter(f -> f.getNameWithExtension().equals("link.txt"))
                .findFirst().orElseThrow();
        assertEquals(EEntryType.E_ENTRY_TYPE_SYMLINK, linkEntry.getEntryType());
    }

    @Test
    void symlinkPointingOutsideTheFolderIsSkipped(@TempDir Path outside) throws IOException {
        Path target = outside.resolve("target.txt");
        Files.write(target, "x".getBytes());
        Path link = root.resolve("escape-link.txt");
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException e) {
            return;
        }
        TMetadata manifest = new ManifestBuilder(root).build();
        assertTrue(manifest.getFilesList().stream().noneMatch(f -> f.getNameWithExtension().equals("escape-link.txt")));
    }

    @Test
    void refusedWindowsNameIsExcludedButRestOfScanSucceeds() throws IOException {
        Files.write(root.resolve("good.txt"), "x".getBytes());
        Path badDir = root.resolve("CON");
        Files.createDirectory(badDir);
        Files.write(badDir.resolve("inner.txt"), "y".getBytes());

        ManifestBuilder builder = new ManifestBuilder(root);
        TMetadata manifest = builder.build();

        assertTrue(manifest.getFilesList().stream().anyMatch(f -> f.getNameWithExtension().equals("good.txt")));
        assertTrue(manifest.getFilesList().stream().noneMatch(f -> f.getNameWithExtension().equals("CON")));
        assertFalse(builder.refusedEntries().isEmpty());
    }

    @Test
    void caseOnlyClashLeavesOnlyOneWinner() throws IOException {
        Files.write(root.resolve("Save.dat"), "a".getBytes());
        Files.write(root.resolve("save.dat"), "b".getBytes());

        ManifestBuilder builder = new ManifestBuilder(root, ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion.current(),
                Set.of("save.dat"));
        TMetadata manifest = builder.build();

        List<TFileMetadata> matches = manifest.getFilesList().stream()
                .filter(f -> f.getNameWithExtension().equalsIgnoreCase("save.dat"))
                .toList();
        assertEquals(1, matches.size());
        assertEquals("save.dat", matches.get(0).getNameWithExtension());
    }

    private static TFileMetadata onlyFileEntry(TMetadata manifest) {
        return manifest.getFilesList().stream()
                .filter(f -> f.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE)
                .findFirst().orElseThrow();
    }
}
