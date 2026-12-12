package ro.deiutzentertainment.nodefilesync.cli.sync;

import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.proto.TFolderRemoval;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Records that this device is leaving a folder, so an interrupted removal can be finished by running it again. */
public final class FolderRemovalState {

    /** The file in a folder's client state that holds the removal. */
    public static final String FILE = "removal.pb";

    private FolderRemovalState() {
    }

    /** The folder's removal, or empty when it is not being removed. */
    public static Optional<TFolderRemoval> read(Path stateRoot, String folderId) throws IOException {
        Path file = file(stateRoot, folderId);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        return Optional.of(TFolderRemoval.parseFrom(AtomicFiles.readOrEmpty(file)));
    }

    static void write(Path stateRoot, String folderId, TFolderRemoval removal) throws IOException {
        AtomicFiles.writeAtomic(file(stateRoot, folderId), removal.toByteArray());
    }

    private static Path file(Path stateRoot, String folderId) {
        return stateRoot.resolve("folders").resolve(folderId).resolve(FILE);
    }
}
