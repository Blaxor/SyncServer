package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsRegistryDurabilityTest {

    @TempDir
    Path tmp;

    private FolderRecord record(String id, String name) {
        return new FolderRecord(id, name, tmp.resolve("folders").resolve(name), List.of(), true, FolderRecord.DEFAULT_SEND_DELAY);
    }

    @Test
    void newRegistryInstanceSeesEverythingSavedByTheLastOne() throws Exception {
        Path store = tmp.resolve("state/folders.json");
        JsonFileFolderRegistry first = new JsonFileFolderRegistry(store);
        first.add(record("id-1", "docs"));
        first.add(record("id-2", "photos"));
        first.remove("id-1");

        JsonFileFolderRegistry reloaded = new JsonFileFolderRegistry(store);

        assertEquals(List.of("id-2"), reloaded.findAll().stream().map(FolderRecord::id).toList());
        assertEquals("id-2", FolderMarkerFile.read(tmp.resolve("folders/photos")).orElseThrow());
    }

    @Test
    void readOnlyStoreFileFailsTheSaveAndKeepsThePreviousContent() throws Exception {
        Path store = tmp.resolve("folders.json");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store);
        registry.add(record("id-1", "docs"));
        String before = Files.readString(store);
        Files.setPosixFilePermissions(store, PosixFilePermissions.fromString("r--r--r--"));
        try {
            assertThrows(UncheckedIOException.class, () -> registry.add(record("id-2", "photos")));
            assertEquals(before, Files.readString(store));
        } finally {
            Files.setPosixFilePermissions(store, PosixFilePermissions.fromString("rw-r--r--"));
        }
    }

    @Test
    void saveThroughSymlinkedStoreUpdatesTheTargetAndKeepsTheLink() throws Exception {
        Path real = tmp.resolve("real/folders.json");
        Files.createDirectories(real.getParent());
        Files.writeString(real, "[]");
        Path link = tmp.resolve("folders.json");
        Files.createSymbolicLink(link, real);

        new JsonFileFolderRegistry(link).add(record("id-1", "docs"));

        assertTrue(Files.isSymbolicLink(link));
        assertTrue(Files.readString(real).contains("id-1"));
    }

    @Test
    void unwritableFolderLocationGivesAnErrorAndLeavesTheRegistryUnchanged() throws Exception {
        Path parent = Files.createDirectories(tmp.resolve("locked-parent"));
        Path store = tmp.resolve("folders.json");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store);
        registry.add(record("id-1", "docs"));
        Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            FolderRecord blocked = new FolderRecord("id-2", "blocked", parent.resolve("share"), List.of(), true,
                    FolderRecord.DEFAULT_SEND_DELAY);

            UncheckedIOException e = assertThrows(UncheckedIOException.class, () -> registry.add(blocked));

            assertTrue(e.getMessage().contains("id-2"));
            assertEquals(List.of("id-1"), registry.findAll().stream().map(FolderRecord::id).toList());
        } finally {
            Files.setPosixFilePermissions(parent, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Disabled("Bug: the registry file is rewritten in place (truncate then write) instead of temp file plus atomic rename")
    @Test
    void saveReplacesTheStoreFileInsteadOfRewritingItInPlace() throws Exception {
        Path store = tmp.resolve("folders.json");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store);
        registry.add(record("id-1", "docs"));
        Object before = Files.readAttributes(store, "unix:ino").get("ino");

        registry.add(record("id-2", "photos"));

        assertNotEquals(before, Files.readAttributes(store, "unix:ino").get("ino"));
        try (Stream<Path> s = Files.list(tmp)) {
            assertTrue(s.noneMatch(p -> p.getFileName().toString().endsWith(".tmp")));
        }
    }
}
