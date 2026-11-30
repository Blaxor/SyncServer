package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderPauseResumeCommandTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearOverride() {
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void pauseTogglesEnabledFlagOff() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("x").toString(), "--name", "x");
        assertTrue(registry.findAll().get(0).enabled());

        CliTestSupport.Result result = CliTestSupport.run("folder", "pause", "x");

        assertEquals(0, result.exitCode(), result.stderr());
        assertFalse(registry.findAll().get(0).enabled());
    }

    @Test
    void resumeTogglesEnabledFlagBackOn() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("x").toString(), "--name", "x");
        CliTestSupport.run("folder", "pause", "x");
        assertFalse(registry.findAll().get(0).enabled());

        CliTestSupport.Result result = CliTestSupport.run("folder", "resume", "x");

        assertEquals(0, result.exitCode(), result.stderr());
        assertTrue(registry.findAll().get(0).enabled());
    }

    @Test
    void pauseOnUnknownFolderFails() {
        CliTestSupport.registry(tempDir);
        assertEquals(1, CliTestSupport.run("folder", "pause", "nope").exitCode());
    }

    @Test
    void resumeOnUnknownFolderFails() {
        CliTestSupport.registry(tempDir);
        assertEquals(1, CliTestSupport.run("folder", "resume", "nope").exitCode());
    }
}
