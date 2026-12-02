package ro.deiutzentertainment.nodefilesync.core.folder;

/**
 * Thrown when a folder's local path is nested inside, or overlaps with, another registered
 * folder's path.
 */
public class FolderPathConflictException extends Exception {

    public FolderPathConflictException(String message) {
        super(message);
    }
}
