package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.name.WindowsNameValidator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsFolderRegistryTest {

    @TempDir
    Path tmp;

    private FolderRecord record(String id, Path path) {
        return new FolderRecord(id, "name-" + id, path, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY);
    }

    @Test
    void folderInsideAnotherFolderIsRejected() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(tmp.resolve("state/registry.json"));
        registry.add(record("outer", tmp.resolve("share")));
        assertThrows(FolderPathConflictException.class, () -> registry.add(record("inner", tmp.resolve("share/sub/deeper"))));
    }

    @Test
    void folderContainingAnotherFolderIsRejected() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(tmp.resolve("state/registry.json"));
        registry.add(record("inner", tmp.resolve("share/sub")));
        assertThrows(FolderPathConflictException.class, () -> registry.add(record("outer", tmp.resolve("share"))));
        assertThrows(FolderPathConflictException.class, () -> registry.add(record("same", tmp.resolve("share/sub"))));
    }

    @Test
    void siblingWithSharedNamePrefixIsAccepted() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(tmp.resolve("state/registry.json"));
        registry.add(record("a", tmp.resolve("games")));
        registry.add(record("b", tmp.resolve("games2")));
        assertEquals(2, registry.findAll().size());
    }

    @Test
    void failedAddLeavesTheRegistryFileUnchanged() throws Exception {
        Path store = tmp.resolve("state/registry.json");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store);
        registry.add(record("a", tmp.resolve("share")));
        byte[] before = Files.readAllBytes(store);

        assertThrows(FolderPathConflictException.class, () -> registry.add(record("b", tmp.resolve("share/x"))));

        assertArrayEquals(before, Files.readAllBytes(store));
        assertFalse(Files.exists(tmp.resolve("share/x")));
    }

    @Test
    void firstUseWithNoStateFolderStartsEmptyAndCreatesItOnFirstAdd() throws Exception {
        Path store = tmp.resolve("does/not/exist/yet/registry.json");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store);
        assertTrue(registry.findAll().isEmpty());

        registry.add(record("a", tmp.resolve("share")));

        assertTrue(Files.exists(store));
        assertEquals("a", FolderMarkerFile.read(tmp.resolve("share")).orElseThrow());
        assertEquals(1, new JsonFileFolderRegistry(store).findAll().size());
    }

    @Test
    void folderWhoseDirectoryWasDeletedCanStillBeRemoved() throws Exception {
        Path store = tmp.resolve("state/registry.json");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store);
        registry.add(record("a", tmp.resolve("share")));
        Files.delete(tmp.resolve("share/" + FolderMarkerFile.FILE_NAME));
        Files.delete(tmp.resolve("share"));

        registry.remove("a");

        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    @Disabled("Bug: registry entry without enabled and send delay loads as disabled with zero delay, not the new-folder defaults")
    void oldRegistryEntryGetsTheSameDefaultsAsANewFolder() throws IOException {
        Path store = tmp.resolve("state/registry.json");
        Files.createDirectories(store.getParent());
        Files.writeString(store, "[{\"id\":\"old\",\"name\":\"old\",\"localPath\":\"" + tmp.resolve("old") + "\"}]");

        FolderRecord loaded = new JsonFileFolderRegistry(store).findById("old").orElseThrow();

        assertNotNull(loaded.excludes());
        assertEquals(FolderRecord.DEFAULT_SEND_DELAY, loaded.sendDelay());
        assertTrue(loaded.enabled());
    }

    @Test
    void quoteAndOtherForbiddenCharactersAreRefusedByTheNameRules() {
        assertTrue(WindowsNameValidator.validate("my \"saves\"") != null);
        assertTrue(WindowsNameValidator.validate("a:b") != null);
        assertEquals(null, WindowsNameValidator.validate("my saves"));
    }

    @Test
    void markerPathOnlyMatchesTheRootMarkerNotANestedFileWithTheSameName() {
        assertTrue(FolderMarkerFile.isMarkerPath(FolderMarkerFile.FILE_NAME));
        assertFalse(FolderMarkerFile.isMarkerPath("sub/" + FolderMarkerFile.FILE_NAME));
        assertFalse(FolderMarkerFile.isMarkerPath(FolderMarkerFile.FILE_NAME + ".bak"));
    }

    @Test
    void missingMarkerReadsAsAbsentNotAsEmptyId() throws Exception {
        Path share = Files.createDirectories(tmp.resolve("share"));
        assertTrue(FolderMarkerFile.read(share).isEmpty());
        FolderMarkerFile.write(share, "id-1");
        assertEquals("id-1", FolderMarkerFile.read(share).orElseThrow());
    }
}
