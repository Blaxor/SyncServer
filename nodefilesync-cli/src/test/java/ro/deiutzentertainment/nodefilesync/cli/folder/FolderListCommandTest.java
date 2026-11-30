package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderListCommandTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearOverride() {
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void listsNothingWhenEmpty() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.Result result = CliTestSupport.run("folder", "list");
        assertEquals(0, result.exitCode());
        assertTrue(result.stdout().contains("No folders registered"), result.stdout());
    }

    @Test
    void listsRegisteredFoldersSortedByName() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("b").toString(), "--name", "bravo");
        CliTestSupport.run("folder", "add", tempDir.resolve("a").toString(), "--name", "alpha");

        CliTestSupport.Result result = CliTestSupport.run("folder", "list");

        assertEquals(0, result.exitCode(), result.stderr());
        String[] lines = result.stdout().strip().split("\\R");
        assertEquals(2, lines.length);
        assertTrue(lines[0].startsWith("alpha\t"), lines[0]);
        assertTrue(lines[1].startsWith("bravo\t"), lines[1]);
    }

    @Test
    void availableIsRefusedWithoutAServer() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.Result result = CliTestSupport.run("folder", "list", "--available");
        assertEquals(1, result.exitCode());
    }
}
