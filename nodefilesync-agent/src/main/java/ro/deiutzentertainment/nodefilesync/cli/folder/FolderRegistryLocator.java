package ro.deiutzentertainment.nodefilesync.cli.folder;

import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.folder.JsonFileFolderRegistry;

/**
 * Opens the {@link FolderRegistry} the {@code folder} commands operate on: the device's folder
 * list, stored under the per-OS state directory ({@link StateDirectory}) so separate CLI
 * invocations see each other's changes.
 *
 * <p>Package-visible mutable field for tests only, so they can point commands at a temp-dir
 * registry instead of the real per-OS state directory.
 */
public final class FolderRegistryLocator {

    private FolderRegistryLocator() {
    }

    private static volatile FolderRegistry override;

    /** Test-only escape hatch: point every folder command at this registry instead of the default. */
    public static void setOverrideForTesting(FolderRegistry registry) {
        override = registry;
    }

    public static FolderRegistry open() {
        if (override != null) {
            return override;
        }
        StateDirectory stateDirectory = new StateDirectory();
        return new JsonFileFolderRegistry(stateDirectory.file("folders.json"));
    }
}
