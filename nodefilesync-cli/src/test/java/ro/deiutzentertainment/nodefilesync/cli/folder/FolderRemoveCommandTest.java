package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderRemoveCommandTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearOverride() {
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void deregistersWithoutTouchingFilesOrMarker() throws IOException {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        Path folderPath = tempDir.resolve("saves");
        CliTestSupport.run("folder", "add", folderPath.toString(), "--name", "game-saves");
        assertEquals(1, registry.findAll().size());

        CliTestSupport.Result result = CliTestSupport.run("folder", "remove", "game-saves");

        assertEquals(0, result.exitCode(), result.stderr());
        assertEquals(0, registry.findAll().size());
        // Local-only deregister: the marker file (and anything else under the folder) is left
        // exactly as it was -- no "sync state propagation" (server unshare, deletion notes,
        // other devices) is attempted; that is D4 scope.
        assertTrue(FolderMarkerFile.read(folderPath).isPresent());
    }

    @Test
    void removeIsCaseInsensitiveOnName() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("saves").toString(), "--name", "Game-Saves");

        CliTestSupport.Result result = CliTestSupport.run("folder", "remove", "game-saves");

        assertEquals(0, result.exitCode(), result.stderr());
        assertEquals(0, registry.findAll().size());
    }

    @Test
    void unknownFolderFails() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.Result result = CliTestSupport.run("folder", "remove", "does-not-exist");
        assertEquals(1, result.exitCode());
    }

    @Test
    void acceptsKeepFilesYesAndForceFlagsAsNoOps() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("saves").toString(), "--name", "game-saves");

        CliTestSupport.Result result = CliTestSupport.run(
                "folder", "remove", "game-saves", "--keep-files", "--yes", "--force");

        assertEquals(0, result.exitCode(), result.stderr());
        assertEquals(0, registry.findAll().size());
    }
}
