package ro.deiutzentertainment.nodefilesync.core.folder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The marker file every shared folder root holds, containing the folder id. Never synced (v1
 * design, section 3: "Each shared folder root holds a marker file whose content is the folder
 * id. It is never synced.").
 *
 * <p>Keeping it out of sync traffic is the scanner/transfer layer's job once it exists; this
 * class only reads and writes the file itself. Callers that build an {@link ExcludeMatcher} for
 * a folder should treat {@link #FILE_NAME} as always excluded, in addition to the user's own
 * patterns.
 */
public final class FolderMarkerFile {

    public static final String FILE_NAME = ".nodefilesync-folder-id";

    /** The temporary space a sync keeps inside a synced folder; it is never synced. */
    public static final String IN_FOLDER_TEMP = ".nodefilesync-tmp";

    private FolderMarkerFile() {
    }

    public static void write(Path folderRoot, String folderId) throws IOException {
        Files.writeString(folderRoot.resolve(FILE_NAME), folderId, StandardCharsets.UTF_8);
    }

    public static Optional<String> read(Path folderRoot) throws IOException {
        Path marker = folderRoot.resolve(FILE_NAME);
        if (!Files.exists(marker)) {
            return Optional.empty();
        }
        return Optional.of(Files.readString(marker, StandardCharsets.UTF_8).trim());
    }

    /** Whether a path, relative to its folder root, is this folder's own marker file. */
    public static boolean isMarkerPath(String relativePath) {
        return FILE_NAME.equals(relativePath);
    }
}
