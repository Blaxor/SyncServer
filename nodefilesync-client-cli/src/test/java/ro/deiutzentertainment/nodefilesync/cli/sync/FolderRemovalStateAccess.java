package ro.deiutzentertainment.nodefilesync.cli.sync;

import ro.deiutzentertainment.nodefilesync.proto.TFolderRemoval;

import java.io.IOException;
import java.nio.file.Path;

/** Lets tests record that a folder is being removed, as {@code folder remove} does. */
final class FolderRemovalStateAccess {

    private FolderRemovalStateAccess() {
    }

    static void mark(Path stateRoot, String folderId) throws IOException {
        FolderRemovalState.write(stateRoot, folderId, TFolderRemoval.newBuilder().build());
    }
}
