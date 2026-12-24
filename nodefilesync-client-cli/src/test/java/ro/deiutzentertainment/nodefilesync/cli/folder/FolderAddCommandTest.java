package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderAddCommandTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearOverride() {
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void addsFolderWritesMarkerAndRegistersIt() throws IOException {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        Path folderPath = tempDir.resolve("saves");

        CliTestSupport.Result result = CliTestSupport.run("folder", "add", folderPath.toString(), "--name", "game-saves");

        assertEquals(0, result.exitCode(), result.stderr());
        List<FolderRecord> all = registry.findAll();
        assertEquals(1, all.size());
        assertEquals("game-saves", all.get(0).name());
        assertEquals(folderPath.toAbsolutePath().normalize(), all.get(0).localPath());

        Optional<String> markerId = FolderMarkerFile.read(folderPath);
        assertTrue(markerId.isPresent());
        assertEquals(all.get(0).id(), markerId.get());
    }

    @Test
    void addWithExcludesStoresNormalizedPatterns() {
        CliTestSupport.registry(tempDir);
        Path folderPath = tempDir.resolve("docs");

        CliTestSupport.Result result = CliTestSupport.run(
                "folder", "add", folderPath.toString(), "--name", "docs",
                "--exclude", "*.tmp", "--exclude", "windows\\style\\path");

        assertEquals(0, result.exitCode(), result.stderr());
        FolderRecord record = FolderRegistryLocator.open().findAll().get(0);
        assertEquals(List.of("*.tmp", "windows/style/path"), record.excludes());
    }

    @Test
    void anExcludePatternThatCannotBeUsedIsRefusedAndNothingIsAdded() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);

        CliTestSupport.Result result = CliTestSupport.run("folder", "add", tempDir.resolve("docs").toString(),
                "--name", "docs", "--exclude", "[z-a]");

        assertEquals(1, result.exitCode());
        assertTrue(result.stderr().contains("[SHARE-323]"), result.stderr());
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void rejectsPathNestedInsideAnExistingFolder() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        Path parent = tempDir.resolve("parent");
        CliTestSupport.Result first = CliTestSupport.run("folder", "add", parent.toString(), "--name", "parent");
        assertEquals(0, first.exitCode(), first.stderr());

        Path child = parent.resolve("child");
        CliTestSupport.Result second = CliTestSupport.run("folder", "add", child.toString(), "--name", "child");

        assertEquals(1, second.exitCode());
        assertTrue(second.stderr().contains("overlaps"), second.stderr());
        assertEquals(1, registry.findAll().size());
    }

    @Test
    void rejectsPathThatContainsAnExistingFolder() throws IOException {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        Path child = tempDir.resolve("parent").resolve("child");
        Files.createDirectories(child);
        CliTestSupport.run("folder", "add", child.toString(), "--name", "child");

        Path parent = tempDir.resolve("parent");
        CliTestSupport.Result result = CliTestSupport.run("folder", "add", parent.toString(), "--name", "parent");

        assertEquals(1, result.exitCode());
        assertEquals(1, registry.findAll().size());
    }

    @Test
    void rejectsDuplicateNameIgnoringCase() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("a").toString(), "--name", "Shared");

        CliTestSupport.Result result = CliTestSupport.run("folder", "add", tempDir.resolve("b").toString(), "--name", "shared");

        assertEquals(1, result.exitCode());
        assertTrue(result.stderr().contains("already registered"), result.stderr());
        assertEquals(1, registry.findAll().size());
    }

    @Test
    void rejectsBlankName() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.Result result = CliTestSupport.run("folder", "add", tempDir.resolve("x").toString(), "--name", "   ");
        assertEquals(1, result.exitCode());
    }

    @Test
    void acceptsADeepName() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.Result result = CliTestSupport.run("folder", "add", tempDir.resolve("a").toString(), "--name", "project/in-sky");
        assertEquals(0, result.exitCode(), result.stderr());
        assertEquals("project/in-sky", registry.findAll().get(0).name());
    }

    @Test
    void storesBackslashAsSlash() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("a").toString(), "--name", "project\\in-sky");
        assertEquals("project/in-sky", registry.findAll().get(0).name());
    }

    @Test
    void rejectsANameInsideOrContainingAnotherFolder() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("a").toString(), "--name", "saves/rimworld");
        CliTestSupport.Result inside = CliTestSupport.run("folder", "add", tempDir.resolve("b").toString(), "--name", "saves/rimworld/save1");
        CliTestSupport.Result outside = CliTestSupport.run("folder", "add", tempDir.resolve("c").toString(), "--name", "saves");
        assertEquals(1, inside.exitCode());
        assertEquals(1, outside.exitCode());
        assertEquals(1, registry.findAll().size());
    }

    @Test
    void rejectsAnInvalidPartAndALongPart() {
        CliTestSupport.registry(tempDir);
        assertEquals(1, CliTestSupport.run("folder", "add", tempDir.resolve("a").toString(), "--name", "project/CON").exitCode());
        assertEquals(1, CliTestSupport.run("folder", "add", tempDir.resolve("b").toString(), "--name", "p/" + "a".repeat(64)).exitCode());
    }
}
