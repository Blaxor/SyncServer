package ro.deiutzentertainment.nodefilesync.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.folder.CliTestSupport;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CheckCommandTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearOverride() {
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void reportsSyncsYesWhenNothingExcludesIt() throws IOException {
        CliTestSupport.registry(tempDir);
        Path folderPath = tempDir.resolve("docs");
        Files.createDirectories(folderPath);
        Path file = folderPath.resolve("notes.txt");
        Files.writeString(file, "hi");
        CliTestSupport.run("folder", "add", folderPath.toString(), "--name", "docs");

        CliTestSupport.Result result = CliTestSupport.run("check", file.toString());

        assertEquals(0, result.exitCode(), result.stderr());
        assertTrue(result.stdout().contains("syncs: yes"), result.stdout());
        assertTrue(result.stdout().contains("winning rule: none"), result.stdout());
    }

    @Test
    void reportsWinningExcludeRuleWhenExcluded() throws IOException {
        CliTestSupport.registry(tempDir);
        Path folderPath = tempDir.resolve("docs");
        Files.createDirectories(folderPath);
        Path file = folderPath.resolve("notes.tmp");
        Files.writeString(file, "hi");
        CliTestSupport.run("folder", "add", folderPath.toString(), "--name", "docs");
        CliTestSupport.run("folder", "exclude", "docs", "add", "*.tmp");

        CliTestSupport.Result result = CliTestSupport.run("check", file.toString());

        assertEquals(0, result.exitCode(), result.stderr());
        assertTrue(result.stdout().contains("syncs: no (excluded)"), result.stdout());
        assertTrue(result.stdout().contains("winning rule: *.tmp"), result.stdout());
    }

    @Test
    void failsForAPathOutsideAnyRegisteredFolder() throws IOException {
        CliTestSupport.registry(tempDir);
        Path outside = tempDir.resolve("elsewhere.txt");
        Files.writeString(outside, "hi");

        CliTestSupport.Result result = CliTestSupport.run("check", outside.toString());

        assertEquals(1, result.exitCode());
    }

    @Test
    void failsForAPathThatDoesNotExist() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.Result result = CliTestSupport.run("check", tempDir.resolve("nope.txt").toString());
        assertEquals(1, result.exitCode());
    }
}
