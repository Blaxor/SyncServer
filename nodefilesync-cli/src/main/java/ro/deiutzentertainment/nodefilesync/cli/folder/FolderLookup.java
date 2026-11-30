package ro.deiutzentertainment.nodefilesync.cli.folder;

import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.Optional;

final class FolderLookup {

    private FolderLookup() {
    }

    static Optional<FolderRecord> byName(FolderRegistry registry, String name) {
        return registry.findAll().stream()
                .filter(f -> f.name().equalsIgnoreCase(name))
                .findFirst();
    }
}
