package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonFileFolderRegistryTest {

    @TempDir
    Path tempDir;

    private FolderRecord record(String name, Path path) {
        return new FolderRecord(UUID.randomUUID().toString(), name, path, List.of("*.tmp"), true, Duration.ofSeconds(7));
    }

    @Test
    void persistsAcrossRegistryInstances() throws FolderPathConflictException {
        Path store = tempDir.resolve("folders.json");
        FolderRecord added;
        {
            FolderRegistry registry = new JsonFileFolderRegistry(store);
            added = registry.add(record("one", tempDir.resolve("one")));
        }
        FolderRegistry reopened = new JsonFileFolderRegistry(store);
        Optional<FolderRecord> found = reopened.findById(added.id());
        assertTrue(found.isPresent());
        assertEquals("one", found.get().name());
        assertEquals(List.of("*.tmp"), found.get().excludes());
        assertEquals(Duration.ofSeconds(7), found.get().sendDelay());
    }

    @Test
    void updateAndRemovePersist() throws FolderPathConflictException {
        Path store = tempDir.resolve("folders.json");
        FolderRegistry registry = new JsonFileFolderRegistry(store);
        FolderRecord added = registry.add(record("one", tempDir.resolve("one")));

        registry.update(added.withEnabled(false));
        FolderRegistry reopened = new JsonFileFolderRegistry(store);
        assertTrue(reopened.findById(added.id()).isPresent());
        assertEquals(false, reopened.findById(added.id()).get().enabled());

        reopened.remove(added.id());
        FolderRegistry reopenedAgain = new JsonFileFolderRegistry(store);
        assertTrue(reopenedAgain.findById(added.id()).isEmpty());
    }

    @Test
    void rejectsOverlapAcrossInstances() throws FolderPathConflictException {
        Path store = tempDir.resolve("folders.json");
        Path path = tempDir.resolve("shared");
        new JsonFileFolderRegistry(store).add(record("first", path));

        FolderRegistry second = new JsonFileFolderRegistry(store);
        assertThrows(FolderPathConflictException.class, () -> second.add(record("second", path)));
    }

    @Test
    void missingStoreFileIsTreatedAsEmpty() {
        FolderRegistry registry = new JsonFileFolderRegistry(tempDir.resolve("does-not-exist.json"));
        assertTrue(registry.findAll().isEmpty());
    }
}
