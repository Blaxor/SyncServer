package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderRegistryTest {

    @TempDir
    Path tempDir;

    private FolderRecord record(String name, Path path) {
        return new FolderRecord(UUID.randomUUID().toString(), name, path, List.of(), true, FolderRecord.DEFAULT_SEND_DELAY);
    }

    @Test
    void addPersistsAndWritesMarkerFile() throws FolderPathConflictException, IOException {
        FolderRegistry registry = new InMemoryFolderRegistry();
        Path folderPath = tempDir.resolve("one");
        FolderRecord added = registry.add(record("one", folderPath));

        Optional<FolderRecord> found = registry.findById(added.id());
        assertTrue(found.isPresent());

        Optional<String> markerId = FolderMarkerFile.read(folderPath);
        assertTrue(markerId.isPresent());
        assertEquals(added.id(), markerId.get());
    }

    @Test
    void rejectsExactDuplicatePath() throws FolderPathConflictException {
        FolderRegistry registry = new InMemoryFolderRegistry();
        Path path = tempDir.resolve("shared");
        registry.add(record("first", path));

        assertThrows(FolderPathConflictException.class, () -> registry.add(record("second", path)));
    }

    @Test
    void rejectsNestedPath() throws FolderPathConflictException, IOException {
        FolderRegistry registry = new InMemoryFolderRegistry();
        Path parent = tempDir.resolve("parent");
        registry.add(record("parent", parent));

        Path child = parent.resolve("child");
        Files.createDirectories(child);
        assertThrows(FolderPathConflictException.class, () -> registry.add(record("child", child)));
    }

    @Test
    void rejectsPathThatContainsAnExistingFolder() throws FolderPathConflictException, IOException {
        FolderRegistry registry = new InMemoryFolderRegistry();
        Path child = tempDir.resolve("parent").resolve("child");
        Files.createDirectories(child);
        registry.add(record("child", child));

        Path parent = tempDir.resolve("parent");
        assertThrows(FolderPathConflictException.class, () -> registry.add(record("parent", parent)));
    }

    @Test
    void acceptsSiblingPaths() throws FolderPathConflictException {
        FolderRegistry registry = new InMemoryFolderRegistry();
        registry.add(record("a", tempDir.resolve("sibling-a")));
        registry.add(record("b", tempDir.resolve("sibling-b")));
        assertEquals(2, registry.findAll().size());
    }

    @Test
    void blankIdIsRejectedByTheRecordItself() {
        assertThrows(IllegalArgumentException.class,
                () -> new FolderRecord("", "name", tempDir, List.of(), true, Duration.ofSeconds(5)));
    }
}
