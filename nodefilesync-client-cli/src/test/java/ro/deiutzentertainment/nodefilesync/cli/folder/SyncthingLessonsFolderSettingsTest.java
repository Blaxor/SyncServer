package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Changing one folder setting leaves the folder's other settings and other folders alone. */
class SyncthingLessonsFolderSettingsTest {

    @TempDir
    Path tmp;

    @AfterEach
    void reset() {
        FolderRegistryLocator.setOverrideForTesting(null);
        ClientStateRoot.setForTesting(null);
    }

    @Test
    void addingAndRemovingAnExcludeKeepsEveryOtherSetting() throws Exception {
        FolderRegistry registry = CliTestSupport.registry(tmp);
        registry.add(new FolderRecord("id-1", "Saves", tmp.resolve("saves"), List.of("a/"), false, Duration.ofSeconds(42)));
        registry.add(new FolderRecord("id-2", "Docs", tmp.resolve("docs"), List.of("b/"), true, Duration.ofSeconds(7)));

        assertEquals(0, CliTestSupport.run("folder", "exclude", "Saves", "add", "*.tmp").exitCode());
        assertEquals(0, CliTestSupport.run("folder", "exclude", "Saves", "remove", "a/").exitCode());

        FolderRecord saves = registry.findById("id-1").orElseThrow();
        assertEquals("Saves", saves.name());
        assertEquals(tmp.resolve("saves").toAbsolutePath().normalize(), saves.localPath());
        assertFalse(saves.enabled());
        assertEquals(Duration.ofSeconds(42), saves.sendDelay());
        assertEquals(List.of("*.tmp"), saves.excludes());

        FolderRecord docs = registry.findById("id-2").orElseThrow();
        assertTrue(docs.enabled());
        assertEquals(Duration.ofSeconds(7), docs.sendDelay());
        assertEquals(List.of("b/"), docs.excludes());
    }

    @Test
    void addingAnExcludeForAnUnknownFolderChangesNothing() throws Exception {
        FolderRegistry registry = CliTestSupport.registry(tmp);
        registry.add(new FolderRecord("id-1", "Saves", tmp.resolve("saves"), List.of("a/"), true, Duration.ofSeconds(5)));

        CliTestSupport.Result r = CliTestSupport.run("folder", "exclude", "Missing", "add", "*.tmp");

        assertEquals(1, r.exitCode());
        assertEquals(List.of("a/"), registry.findById("id-1").orElseThrow().excludes());
    }
}
