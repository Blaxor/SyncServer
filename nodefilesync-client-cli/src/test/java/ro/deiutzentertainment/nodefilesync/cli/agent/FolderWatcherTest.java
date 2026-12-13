package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.FolderWatcher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderSync;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The file watcher on a real folder: what it reports, including folders created later. */
class FolderWatcherTest {

    @TempDir
    Path root;

    private final Set<String> seen = ConcurrentHashMap.newKeySet();
    private FolderWatcher watcher;

    @AfterEach
    void stop() {
        if (watcher != null) {
            watcher.close();
        }
    }

    private void watch() throws Exception {
        watcher = FolderWatcher.start(root, seen::add);
    }

    private static void await(BooleanSupplier condition, String what) throws Exception {
        long end = System.nanoTime() + 10_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("not seen within 10 seconds: " + what);
            }
            Thread.sleep(20);
        }
    }

    @Test
    void aNewFileIsReported() throws Exception {
        watch();

        Files.writeString(root.resolve("a.txt"), "x");

        await(() -> seen.contains("a.txt"), "a.txt");
    }

    @Test
    void aChangedFileIsReported() throws Exception {
        Files.writeString(root.resolve("a.txt"), "x");
        watch();

        Files.writeString(root.resolve("a.txt"), "longer");

        await(() -> seen.contains("a.txt"), "a.txt");
    }

    @Test
    void aRemovedFileIsReported() throws Exception {
        Files.writeString(root.resolve("a.txt"), "x");
        watch();

        Files.delete(root.resolve("a.txt"));

        await(() -> seen.contains("a.txt"), "a.txt");
    }

    @Test
    void aFileInAnExistingSubfolderIsReportedWithItsRelativePath() throws Exception {
        Files.createDirectories(root.resolve("sub/deep"));
        watch();

        Files.writeString(root.resolve("sub/deep/a.txt"), "x");

        await(() -> seen.contains("sub/deep/a.txt"), "sub/deep/a.txt");
    }

    @Test
    void aSubfolderCreatedLaterIsWatchedAndItsFilesAreReported() throws Exception {
        watch();

        Files.createDirectories(root.resolve("new/inner"));
        await(() -> seen.contains("new/inner"), "new/inner");
        Files.writeString(root.resolve("new/inner/a.txt"), "x");

        await(() -> seen.contains("new/inner/a.txt"), "new/inner/a.txt");
    }

    @Test
    void filesPutIntoAFolderBeforeItIsWatchedAreReportedWhenItIsFound() throws Exception {
        watch();
        Path made = Files.createDirectories(root.resolve("fast/er"));
        Files.writeString(made.resolve("early.txt"), "x");
        Files.writeString(root.resolve("fast/also.txt"), "y");

        await(() -> seen.contains("fast/er/early.txt") && seen.contains("fast/also.txt"), "early files");
    }

    @Test
    void aWholeFolderCopiedInIsReportedFileByFile() throws Exception {
        watch();
        Path copy = Files.createDirectories(root.resolve("saves/slot1"));
        for (int i = 0; i < 20; i++) {
            Files.writeString(copy.resolve("part" + i), "x");
        }

        await(() -> {
            for (int i = 0; i < 20; i++) {
                if (!seen.contains("saves/slot1/part" + i)) {
                    return false;
                }
            }
            return true;
        }, "all twenty files");
    }

    @Test
    void manyFilesWithACommonPrefixAreAllReported() throws Exception {
        watch();

        for (int i = 0; i < 50; i++) {
            Files.writeString(root.resolve("autosave_" + i + ".sav"), "x");
        }

        await(() -> {
            for (int i = 0; i < 50; i++) {
                if (!seen.contains("autosave_" + i + ".sav")) {
                    return false;
                }
            }
            return true;
        }, "fifty autosaves");
    }

    @Test
    void theMarkerFileAndTheTemporarySpaceAreNeverReported() throws Exception {
        watch();

        Files.writeString(root.resolve(FolderMarkerFile.FILE_NAME), "id");
        Files.createDirectories(root.resolve(FolderSync.IN_FOLDER_TEMP + "/part"));
        Files.writeString(root.resolve(FolderSync.IN_FOLDER_TEMP + "/part/chunk"), "x");
        Files.writeString(root.resolve("last.txt"), "x");
        await(() -> seen.contains("last.txt"), "last.txt");

        assertFalse(seen.contains(FolderMarkerFile.FILE_NAME), seen.toString());
        assertTrue(seen.stream().noneMatch(p -> p.startsWith(FolderSync.IN_FOLDER_TEMP)), seen.toString());
    }

    @Test
    void nothingIsReportedAfterTheWatcherIsClosed() throws Exception {
        watch();
        watcher.close();

        Files.writeString(root.resolve("after.txt"), "x");
        Thread.sleep(300);

        assertTrue(seen.isEmpty(), seen.toString());
    }

    @Test
    void whenTheFolderItselfIsRemovedTheWatcherIsBrokenAndReportsTheWholeFolder() throws Exception {
        Path inner = Files.createDirectories(root.resolve("gone"));
        watcher = FolderWatcher.start(inner, seen::add);

        Files.delete(inner);

        await(watcher::broken, "broken watcher");
        await(() -> seen.contains(""), "whole-folder report");
    }

    @Test
    void aMissingFolderCannotBeWatched() {
        assertThrows(java.io.IOException.class, () -> FolderWatcher.start(root.resolve("missing"), seen::add));
    }

    @Test
    void aFolderWithManySubfoldersIsWatchedThroughout() throws Exception {
        for (int i = 0; i < 30; i++) {
            Files.createDirectories(root.resolve("d" + i + "/e"));
        }
        watch();

        for (int i = 0; i < 30; i++) {
            Files.writeString(root.resolve("d" + i + "/e/f.txt"), "x");
        }

        await(() -> {
            List<Integer> missing = new java.util.ArrayList<>();
            for (int i = 0; i < 30; i++) {
                if (!seen.contains("d" + i + "/e/f.txt")) {
                    missing.add(i);
                }
            }
            return missing.isEmpty();
        }, "a file in each of thirty subfolders");
    }
}
