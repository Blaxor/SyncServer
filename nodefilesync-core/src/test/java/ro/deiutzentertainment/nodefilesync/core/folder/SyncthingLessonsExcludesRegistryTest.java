package ro.deiutzentertainment.nodefilesync.core.folder;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsExcludesRegistryTest {

    @TempDir
    Path tmp;

    private FolderRecord record(String id, String name, List<String> excludes) {
        return new FolderRecord(id, name, tmp.resolve(name), excludes, true, FolderRecord.DEFAULT_SEND_DELAY);
    }

    @Test
    void leadingAndTrailingSpacesInPatternsSurviveSaveAndReload() throws Exception {
        Path store = tmp.resolve("folders.json");
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(store);
        registry.add(record("id-1", "docs", List.of("\\ lead.txt", " spaced name ", "#kept")));

        List<String> reloaded = new JsonFileFolderRegistry(store).findAll().get(0).excludes();
        assertEquals(List.of("\\ lead.txt", " spaced name ", "#kept"), reloaded);
    }

    @Test
    void excludesOfOneFolderAreNotSharedWithAnotherFolder() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(tmp.resolve("folders.json"));
        registry.add(record("id-1", "first", List.of("*.tmp", "build/")));
        registry.add(record("id-2", "second", List.of()));

        assertEquals(List.of("*.tmp", "build/"), registry.findById("id-1").orElseThrow().excludes());
        assertTrue(registry.findById("id-2").orElseThrow().excludes().isEmpty());
    }

    @Test
    void changingOneFoldersExcludesLeavesOtherFoldersUntouched() throws Exception {
        JsonFileFolderRegistry registry = new JsonFileFolderRegistry(tmp.resolve("folders.json"));
        FolderRecord first = registry.add(record("id-1", "first", List.of("*.tmp")));
        registry.add(record("id-2", "second", List.of("*.bak")));

        registry.update(first.withExcludes(List.of("*.log")));

        assertEquals(List.of("*.log"), registry.findById("id-1").orElseThrow().excludes());
        assertEquals(List.of("*.bak"), registry.findById("id-2").orElseThrow().excludes());
    }

    @Test
    void excludeOrderIsKeptAfterReload() throws Exception {
        Path store = tmp.resolve("folders.json");
        new JsonFileFolderRegistry(store).add(record("id-1", "docs", List.of("*", "!a", "!b/", "c")));
        assertEquals(List.of("*", "!a", "!b/", "c"), new JsonFileFolderRegistry(store).findAll().get(0).excludes());
    }

    @Test
    void reloadedExcludesGiveTheSameDecisionsAsTheOriginals() throws Exception {
        Path store = tmp.resolve("folders.json");
        List<String> rules = List.of("*", "!/keep/", "!/keep/**");
        new JsonFileFolderRegistry(store).add(record("id-1", "docs", rules));
        ExcludeMatcher before = ExcludeMatcher.compile(rules, CaseSensitivity.CASE_SENSITIVE);
        ExcludeMatcher after = ExcludeMatcher.compile(
                new JsonFileFolderRegistry(store).findAll().get(0).excludes(), CaseSensitivity.CASE_SENSITIVE);
        for (String p : new String[]{"keep/a.txt", "other/a.txt", "keep"}) {
            assertEquals(before.isExcluded(p, false, false), after.isExcluded(p, false, false), p);
        }
    }
}
