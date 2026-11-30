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

class StatusCommandTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearOverride() {
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void reportsFileAndChunkCounts() throws IOException {
        CliTestSupport.registry(tempDir);
        Path folderPath = tempDir.resolve("saves");
        Files.createDirectories(folderPath);
        Files.writeString(folderPath.resolve("a.txt"), "hello world");
        Files.writeString(folderPath.resolve("b.txt"), "goodbye world");
        CliTestSupport.run("folder", "add", folderPath.toString(), "--name", "saves");

        CliTestSupport.Result result = CliTestSupport.run("status", "saves");

        assertEquals(0, result.exitCode(), result.stderr());
        assertTrue(result.stdout().contains("files: 2"), result.stdout());
        assertTrue(result.stdout().contains("skipped links: 0"), result.stdout());
        assertTrue(result.stdout().contains("refused: 0"), result.stdout());
    }

    @Test
    void reportsRefusedNameWithRenameHint() throws IOException {
        CliTestSupport.registry(tempDir);
        Path folderPath = tempDir.resolve("saves");
        Files.createDirectories(folderPath);
        Files.writeString(folderPath.resolve("CON"), "hi");
        CliTestSupport.run("folder", "add", folderPath.toString(), "--name", "saves");

        CliTestSupport.Result result = CliTestSupport.run("status", "saves");

        assertEquals(0, result.exitCode(), result.stderr());
        assertTrue(result.stdout().contains("refused: 1"), result.stdout());
        assertTrue(result.stdout().contains("CON: ") && result.stdout().contains("reserved device name"), result.stdout());
    }

    @Test
    void failsForUnknownFolder() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.Result result = CliTestSupport.run("status", "nope");
        assertEquals(1, result.exitCode());
    }
}
