package ro.deiutzentertainment.nodefilesync.core.folder;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

/**
 * Thrown when a folder's local path is nested inside, or overlaps with, another registered
 * folder's path.
 */
public class FolderPathConflictException extends Exception implements CodedError {

    public FolderPathConflictException(String message) {
        super(message);
    }

    @Override
    public ErrorCode code() {
        return ErrorCode.FOLDER_PATH_CONFLICT;
    }
}
