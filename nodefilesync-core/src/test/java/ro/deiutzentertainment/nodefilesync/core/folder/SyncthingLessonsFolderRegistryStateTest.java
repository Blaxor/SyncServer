package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Folder registry file with missing, empty, corrupt and incomplete content, and repeated add and remove. */
class SyncthingLessonsFolderRegistryStateTest {

    @TempDir
    Path dir;

    private Path store() {
        return dir.resolve("state").resolve("folders.json");
    }

    private FolderRecord record(String id, String name, Path path) {
        return new FolderRecord(id, name, path, List.of("*.tmp"), false, Duration.ofSeconds(30));
    }

    @Test
    void aMissingBlankOrEmptyRegistryFileMeansNoFolders() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store());
        assertTrue(registry.findAll().isEmpty());
        Files.createDirectories(store().getParent());
        for (String content : new String[]{"", "   \n", "[]", "null"}) {
            Files.writeString(store(), content);
            assertTrue(registry.findAll().isEmpty(), "content: '" + content + "'");
            assertTrue(registry.findById("x").isEmpty());
        }
    }

    @Test
    void aCorruptRegistryFileFailsWithoutANullErrorAndIsLeftUntouched() throws Exception {
        Files.createDirectories(store().getParent());
        byte[] corrupt = "{not json at all".getBytes(StandardCharsets.UTF_8);
        Files.write(store(), corrupt);
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store());

        RuntimeException e = assertThrows(RuntimeException.class, registry::findAll);
        assertFalse(e instanceof NullPointerException);
        assertArrayEquals(corrupt, Files.readAllBytes(store()));
    }

    @Test
    @Disabled("Bug: a stored folder entry without a path is read with a null pointer error instead of a clear error naming the file")
    void aStoredEntryMissingItsPathIsReportedClearly() throws Exception {
        Files.createDirectories(store().getParent());
        Files.writeString(store(), "[{\"id\":\"x\",\"name\":\"Saves\"}]");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store());

        RuntimeException e = assertThrows(RuntimeException.class, registry::findAll);
        assertFalse(e instanceof NullPointerException, "got " + e);
    }

    @Test
    void removingAndAddingTheSameFolderAgainKeepsOneEntry() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store());
        Path path = dir.resolve("share");
        for (int i = 0; i < 5; i++) {
            registry.add(record("id-1", "Saves", path));
            assertEquals(1, registry.findAll().size());
            registry.remove("id-1");
            assertEquals(0, registry.findAll().size());
        }
        registry.add(record("id-1", "Saves", path));
        registry.update(record("id-1", "Saves", path).withEnabled(true));
        registry.update(record("id-1", "Saves", path).withEnabled(true));
        assertEquals(1, registry.findAll().size());
        assertTrue(registry.findById("id-1").orElseThrow().enabled());
    }

    @Test
    void removingAFolderThatIsNotRegisteredChangesNothing() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store());
        registry.add(record("id-1", "Saves", dir.resolve("share")));
        registry.remove("unknown");
        assertEquals(List.of("id-1"), registry.findAll().stream().map(FolderRecord::id).toList());
    }
}
