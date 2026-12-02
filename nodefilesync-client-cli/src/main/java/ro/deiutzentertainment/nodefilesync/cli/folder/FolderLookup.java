package ro.deiutzentertainment.nodefilesync.cli.folder;

import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.Optional;

/** Public so the top-level {@code check}/{@code status} commands (outside this package) can
 * resolve a folder name the same way the {@code folder} subcommands do. */
public final class FolderLookup {

    private FolderLookup() {
    }

    public static Optional<FolderRecord> byName(FolderRegistry registry, String name) {
        return registry.findAll().stream()
                .filter(f -> f.name().equalsIgnoreCase(name))
                .findFirst();
    }
}
