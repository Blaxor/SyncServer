package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.FolderWatcher;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Watcher lessons: folders that come and go, odd links, failures, and what the watcher must never do. */
class SyncthingLessonsAgentWatcherTest {

    @TempDir
    Path root;

    private final Set<String> seen = ConcurrentHashMap.newKeySet();
    private FolderWatcher watcher;

    @AfterEach
    void stop() throws IOException {
        if (watcher != null) {
            watcher.close();
        }
        Path locked = root.resolve("locked");
        if (Files.exists(locked)) {
            Files.setPosixFilePermissions(locked, PosixFilePermissions.fromString("rwxr-xr-x"));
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

    private static void deleteTree(Path dir) throws IOException {
        try (var s = Files.walk(dir)) {
            for (Path p : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }

    @Test
    void filesInAFolderCreatedAfterTheStartAreReported() throws Exception {
        watch();

        Files.createDirectories(root.resolve("saves/slot1"));
        Files.writeString(root.resolve("saves/slot1/game.sav"), "x");

        await(() -> seen.contains("saves/slot1/game.sav"), "file in a new nested folder");
        seen.clear();
        Files.writeString(root.resolve("saves/slot1/game.sav"), "changed again");
        await(() -> seen.contains("saves/slot1/game.sav"), "later change in the new folder");
    }

    @Test
    void aFolderDeletedAndCreatedAgainIsWatchedAgain() throws Exception {
        Files.createDirectories(root.resolve("saves"));
        watch();
        deleteTree(root.resolve("saves"));
        await(() -> seen.contains("saves"), "removal");

        Files.createDirectories(root.resolve("saves"));
        await(() -> seen.contains("saves"), "re-creation");
        seen.clear();
        Files.writeString(root.resolve("saves/after.sav"), "x");

        await(() -> seen.contains("saves/after.sav"), "file in the re-created folder");
    }

    @Test
    void aFolderRenamedAndRenamedBackKeepsReportingChangesInsideWithTheRightPath() throws Exception {
        Files.createDirectories(root.resolve("saves"));
        watch();
        Files.move(root.resolve("saves"), root.resolve("old-saves"));
        await(() -> seen.contains("old-saves"), "renamed folder");
        Files.move(root.resolve("old-saves"), root.resolve("saves"));
        await(() -> seen.contains("saves"), "renamed back");
        seen.clear();

        Files.writeString(root.resolve("saves/slot.sav"), "x");

        await(() -> seen.contains("saves/slot.sav"), "change under the original name");
    }

    @Test
    void aRenamedFileIsReportedByAtLeastOneOfItsTwoNames() throws Exception {
        Files.writeString(root.resolve("a.sav"), "x");
        watch();

        Files.move(root.resolve("a.sav"), root.resolve("b.sav"));

        await(() -> seen.contains("a.sav") || seen.contains("b.sav"), "either name of the rename");
    }

    @Test
    void foldersWhoseNamesShareAPrefixAreEachWatched() throws Exception {
        Files.createDirectories(root.resolve("save"));
        Files.createDirectories(root.resolve("save2"));
        Files.createDirectories(root.resolve("save/save2"));
        watch();

        Files.writeString(root.resolve("save/a"), "1");
        Files.writeString(root.resolve("save2/b"), "2");
        Files.writeString(root.resolve("save/save2/c"), "3");

        await(() -> seen.containsAll(Set.of("save/a", "save2/b", "save/save2/c")), "all three paths");
    }

    @Test
    void aFileCutToZeroBytesIsReported() throws Exception {
        Files.writeString(root.resolve("a.sav"), "content");
        watch();

        Files.write(root.resolve("a.sav"), new byte[0]);

        await(() -> seen.contains("a.sav"), "truncate to empty");
    }

    @Test
    void aPermissionOnlyChangeIsReported() throws Exception {
        Files.writeString(root.resolve("run.sh"), "x");
        watch();

        Files.setPosixFilePermissions(root.resolve("run.sh"), PosixFilePermissions.fromString("rwxr-xr-x"));

        await(() -> seen.contains("run.sh"), "mode change");
    }

    @Test
    void entriesDirectlyInTheShareRootCarryNoLeadingSlash() throws Exception {
        watch();

        Files.writeString(root.resolve("top.sav"), "x");

        await(() -> seen.contains("top.sav"), "top-level path");
        assertTrue(seen.stream().noneMatch(p -> p.startsWith("/") || p.contains("\\")), seen.toString());
    }

    @Test
    void removingAWholeTreeIsReportedSoTheNextSyncSeesEveryFileGone() throws Exception {
        Files.createDirectories(root.resolve("saves/a/b"));
        Files.writeString(root.resolve("saves/a/b/x.sav"), "x");
        Files.writeString(root.resolve("saves/y.sav"), "y");
        watch();

        deleteTree(root.resolve("saves"));

        await(() -> seen.contains("saves"), "the removed top folder");
    }

    @Test
    void aDanglingLinkDoesNotStopTheWatcher() throws Exception {
        Files.createSymbolicLink(root.resolve("dangling"), root.resolve("nowhere"));
        watch();

        Files.writeString(root.resolve("a.sav"), "x");

        await(() -> seen.contains("a.sav"), "change next to a dangling link");
    }

    @Test
    void changesInsideALinkedFolderOutsideTheShareAreNotReportedAndDoNotBreakTheWatcher(@TempDir Path outside)
            throws Exception {
        Files.createSymbolicLink(root.resolve("link"), outside);
        watch();

        Files.writeString(outside.resolve("elsewhere.txt"), "x");
        Files.writeString(root.resolve("a.sav"), "x");

        await(() -> seen.contains("a.sav"), "a change in the share");
        assertTrue(seen.stream().noneMatch(p -> p.contains("elsewhere")), seen.toString());
        assertFalse(watcher.broken());
    }

    @Test
    void aFolderThatCannotBeListedDoesNotStopTheRestFromBeingWatched() throws Exception {
        Files.createDirectories(root.resolve("locked"));
        Files.setPosixFilePermissions(root.resolve("locked"), PosixFilePermissions.fromString("---------"));

        watch();
        Files.writeString(root.resolve("a.sav"), "x");

        await(() -> seen.contains("a.sav"), "change next to an unlistable folder");
    }

    @Test
    void aMissingFolderFailsToStartAndTheMessageNamesThePath() {
        Path missing = root.resolve("not-mounted");

        IOException e = assertThrows(IOException.class, () -> FolderWatcher.start(missing, p -> { }));

        assertTrue(e instanceof NoSuchFileException || e.getMessage().contains("not-mounted"), e.toString());
        assertTrue(String.valueOf(e.getMessage()).contains("not-mounted"), String.valueOf(e.getMessage()));
    }

    @Test
    void theFolderItselfRemovedReportsTheWholeFolderAndMarksTheWatcherBroken() throws Exception {
        Path inner = Files.createDirectories(root.resolve("share"));
        watcher = FolderWatcher.start(inner, seen::add);

        deleteTree(inner);

        await(() -> seen.contains("") && watcher.broken(), "root removal");
    }

    @Test
    void manyFoldersAreWatchedAndAllChangesArrive() throws Exception {
        for (int i = 0; i < 300; i++) {
            Files.createDirectories(root.resolve("d" + i + "/sub"));
        }
        watch();

        Files.writeString(root.resolve("d0/sub/first"), "x");
        Files.writeString(root.resolve("d299/sub/last"), "x");

        await(() -> seen.contains("d0/sub/first") && seen.contains("d299/sub/last"), "first and last folder");
    }

    @Test
    void closingTheWatcherTwiceIsHarmless() throws Exception {
        watch();

        watcher.close();
        watcher.close();

        Files.writeString(root.resolve("late.sav"), "x");
        Thread.sleep(200);
        assertFalse(seen.contains("late.sav"));
    }

    @Test
    @Disabled("Bug: when the change listener throws, the watcher thread ends without a word and broken() stays false, "
            + "so the folder is never watched again until the agent restarts")
    void aListenerThatThrowsOnceDoesNotEndTheWatching() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        watcher = FolderWatcher.start(root, path -> {
            if (calls.getAndIncrement() == 0) {
                throw new IllegalStateException("listener failed");
            }
            seen.add(path);
        });

        Files.writeString(root.resolve("first.sav"), "x");
        await(() -> calls.get() >= 1, "first event");
        Thread.sleep(200);
        Files.writeString(root.resolve("second.sav"), "x");

        await(() -> seen.contains("second.sav") || watcher.broken(), "second event or a broken flag");
    }
}
