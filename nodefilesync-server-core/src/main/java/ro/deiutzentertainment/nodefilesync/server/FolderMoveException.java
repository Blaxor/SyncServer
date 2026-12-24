package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

/** A folder move was refused or failed. */
public final class FolderMoveException extends Exception implements CodedError {

    private final ErrorCode code;

    public FolderMoveException(ErrorCode code, String message) {
        this(code, message, null);
    }

    public FolderMoveException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    @Override
    public ErrorCode code() {
        return code;
    }
}
