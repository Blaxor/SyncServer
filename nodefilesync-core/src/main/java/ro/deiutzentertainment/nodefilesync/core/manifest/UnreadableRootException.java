package ro.deiutzentertainment.nodefilesync.core.manifest;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.nio.file.Path;

/** The folder root does not exist, is not a directory, or cannot be listed. Per the design
 * doc (§3): "a missing or unreadable root is an error, never an empty manifest" -- callers
 * must not treat this as "nothing to sync". */
public class UnreadableRootException extends RuntimeException implements CodedError {

    public UnreadableRootException(Path root, Throwable cause) {
        super("Folder root is missing or unreadable: " + root, cause);
    }

    public UnreadableRootException(Path root) {
        super("Folder root is missing or unreadable: " + root);
    }

    @Override
    public ErrorCode code() {
        return ErrorCode.LOCAL_FOLDER_MISSING;
    }
}
