package ro.deiutzentertainment.nodefilesync.cli.folder;

import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.Optional;

/** Shared enable/disable (CLI manual: {@code pause}/{@code resume}) logic for folder commands. */
final class FolderEnabledToggle {

    private FolderEnabledToggle() {
    }

    static int set(String name, boolean enabled, String pastTenseVerb) {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> found = FolderLookup.byName(registry, name);
        if (found.isEmpty()) {
            System.err.println("folder " + (enabled ? "resume" : "pause") + ": no folder named '" + name + "'");
            return 1;
        }
        registry.update(found.get().withEnabled(enabled));
        System.out.println("Folder '" + found.get().name() + "' " + pastTenseVerb + ".");
        return 0;
    }
}
