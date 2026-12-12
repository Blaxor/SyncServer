package ro.deiutzentertainment.nodefilesync.cli.sync;

import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

/** Stops this device syncing a folder: its marker, temporary space, state and registry entry go; its files stay. */
public final class FolderLeave {

    private FolderLeave() {
    }

    public static void dropLocal(FolderRecord folder, FolderRegistry registry, Path stateRoot) throws IOException {
        Path root = folder.localPath();
        if (FolderMarkerFile.read(root).map(folder.id()::equals).orElse(false)) {
            Files.deleteIfExists(root.resolve(FolderMarkerFile.FILE_NAME));
        }
        deleteTree(root.resolve(FolderSync.IN_FOLDER_TEMP));
        deleteTree(stateRoot.resolve("folders").resolve(folder.id()));
        registry.remove(folder.id());
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> all = Files.walk(dir)) {
            for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
