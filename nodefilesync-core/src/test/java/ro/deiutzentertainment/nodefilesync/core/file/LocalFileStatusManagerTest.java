package ro.deiutzentertainment.nodefilesync.core.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.ApplicationDataHelper;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.proto.TSyncedFile;

import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalFileStatusManagerTest {

    @Test
    void entriesAreKeyedByFolderAndPathNotByTheWholeRecord(@TempDir Path root) {
        // Regression for the original bug: the map was keyed by the whole TMetadata object, so
        // two updates that should refer to the same file (same folder, same path) never merged.
        ApplicationDataHelper helper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager manager = new LocalFileStatusManager(helper);

        manager.updateFile("folder-1", "save.dat", 10, 1000, new byte[]{1});
        manager.updateFile("folder-1", "save.dat", 20, 2000, new byte[]{2});

        assertEquals(1, manager.getAll("folder-1").size(), "a second update to the same path must replace, not duplicate");
        TSyncedFile current = manager.getFile("folder-1", "save.dat").orElseThrow();
        assertEquals(20, current.getSize());
        assertEquals(2000, current.getMtimeMillis());
    }

    @Test
    void updateIsActuallyStoredAndVisibleImmediately(@TempDir Path root) {
        // Regression for the original bug: updateStatus built a new record but never stored it
        // back into the map in every path, so the update was silently lost.
        ApplicationDataHelper helper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager manager = new LocalFileStatusManager(helper);

        manager.updateFile("folder-1", "a.txt", 5, 500, new byte[]{9});

        Optional<TSyncedFile> result = manager.getFile("folder-1", "a.txt");
        assertTrue(result.isPresent());
        assertEquals(5, result.get().getSize());
    }

    @Test
    void differentFoldersDoNotMergeEvenWithTheSamePath(@TempDir Path root) {
        ApplicationDataHelper helper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager manager = new LocalFileStatusManager(helper);

        manager.updateFile("folder-1", "same.txt", 1, 1, new byte[]{1});
        manager.updateFile("folder-2", "same.txt", 2, 2, new byte[]{2});

        assertEquals(1, manager.getFile("folder-1", "same.txt").orElseThrow().getSize());
        assertEquals(2, manager.getFile("folder-2", "same.txt").orElseThrow().getSize());
    }

    @Test
    void stateSurvivesARestart(@TempDir Path root) {
        ApplicationDataHelper firstHelper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager firstManager = new LocalFileStatusManager(firstHelper);
        firstManager.updateFile("folder-1", "save.dat", 99, 12345, new byte[]{7, 8, 9});
        firstManager.save("folder-1");

        // "Restart": fresh instances over the same on-disk directory, as a new process would see.
        ApplicationDataHelper afterRestartHelper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager afterRestartManager = new LocalFileStatusManager(afterRestartHelper);

        TSyncedFile reloaded = afterRestartManager.getFile("folder-1", "save.dat").orElseThrow();
        assertEquals(99, reloaded.getSize());
        assertEquals(12345, reloaded.getMtimeMillis());
    }

    @Test
    void removedFileIsGoneAfterSaveAndRestart(@TempDir Path root) {
        ApplicationDataHelper firstHelper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager firstManager = new LocalFileStatusManager(firstHelper);
        firstManager.updateFile("folder-1", "gone.txt", 1, 1, new byte[]{1});
        firstManager.save("folder-1");
        firstManager.removeFile("folder-1", "gone.txt");
        firstManager.save("folder-1");

        ApplicationDataHelper afterRestartHelper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager afterRestartManager = new LocalFileStatusManager(afterRestartHelper);
        assertFalse(afterRestartManager.getFile("folder-1", "gone.txt").isPresent());
    }

    @Test
    void unknownFolderStartsEmptyRatherThanThrowing(@TempDir Path root) {
        ApplicationDataHelper helper = new ApplicationDataHelper(new StateDirectory(root));
        LocalFileStatusManager manager = new LocalFileStatusManager(helper);
        assertTrue(manager.getAll("never-seen-before").isEmpty());
    }
}
