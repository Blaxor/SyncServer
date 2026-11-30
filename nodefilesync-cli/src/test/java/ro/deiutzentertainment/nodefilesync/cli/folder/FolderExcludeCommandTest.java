package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FolderExcludeCommandTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearOverride() {
        FolderRegistryLocator.setOverrideForTesting(null);
    }

    @Test
    void addThenListRoundTripsThroughExcludeMatcher() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("docs").toString(), "--name", "docs");

        CliTestSupport.Result added = CliTestSupport.run("folder", "exclude", "docs", "add", "*.tmp");
        assertEquals(0, added.exitCode(), added.stderr());

        CliTestSupport.Result listed = CliTestSupport.run("folder", "exclude", "docs", "list");
        assertEquals(0, listed.exitCode());
        assertTrue(listed.stdout().contains("*.tmp"), listed.stdout());

        FolderRecord record = registry.findAll().get(0);
        assertEquals(List.of("*.tmp"), record.excludes());

        ExcludeMatcher matcher = ExcludeMatcher.compile(record.excludes(), CaseSensitivity.CASE_SENSITIVE);
        assertTrue(matcher.isExcluded("notes.tmp", false, false));
        assertFalse(matcher.isExcluded("notes.txt", false, false));
    }

    @Test
    void windowsStylePatternIsNormalizedBeforeStorageAndMatching() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("docs").toString(), "--name", "docs");

        CliTestSupport.run("folder", "exclude", "docs", "add", "build\\output");

        FolderRecord record = registry.findAll().get(0);
        assertEquals(List.of("build/output"), record.excludes());
        ExcludeMatcher matcher = ExcludeMatcher.compile(record.excludes(), CaseSensitivity.CASE_SENSITIVE);
        assertTrue(matcher.isExcluded("build/output", true, false));
    }

    @Test
    void removeTakesPatternOutAndMatcherNoLongerExcludesIt() {
        FolderRegistry registry = CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("docs").toString(), "--name", "docs");
        CliTestSupport.run("folder", "exclude", "docs", "add", "*.tmp");

        CliTestSupport.Result removed = CliTestSupport.run("folder", "exclude", "docs", "remove", "*.tmp");

        assertEquals(0, removed.exitCode(), removed.stderr());
        FolderRecord record = registry.findAll().get(0);
        assertEquals(List.of(), record.excludes());
        ExcludeMatcher matcher = ExcludeMatcher.compile(record.excludes(), CaseSensitivity.CASE_SENSITIVE);
        assertFalse(matcher.isExcluded("notes.tmp", false, false));
    }

    @Test
    void removingAPatternThatIsNotThereFails() {
        CliTestSupport.registry(tempDir);
        CliTestSupport.run("folder", "add", tempDir.resolve("docs").toString(), "--name", "docs");

        CliTestSupport.Result result = CliTestSupport.run("folder", "exclude", "docs", "remove", "*.tmp");

        assertEquals(1, result.exitCode());
    }

    @Test
    void unknownFolderFailsForAllSubcommands() {
        CliTestSupport.registry(tempDir);
        assertEquals(1, CliTestSupport.run("folder", "exclude", "nope", "list").exitCode());
        assertEquals(1, CliTestSupport.run("folder", "exclude", "nope", "add", "*.tmp").exitCode());
        assertEquals(1, CliTestSupport.run("folder", "exclude", "nope", "remove", "*.tmp").exitCode());
    }
}
