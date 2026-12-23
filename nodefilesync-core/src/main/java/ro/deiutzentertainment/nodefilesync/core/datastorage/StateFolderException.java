package ro.deiutzentertainment.nodefilesync.core.datastorage;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.io.IOException;
import java.nio.file.Path;

/** The state folder cannot be used: it could not be created, its lock file not opened, or its path is too long. */
public class StateFolderException extends IOException implements CodedError {

    private final ErrorCode code;

    StateFolderException(Path stateRoot, IOException cause) {
        super("cannot use the state folder " + stateRoot + ": " + cause, cause);
        this.code = ErrorCode.STATE_NOT_WRITABLE;
    }

    private StateFolderException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    /** The state folder's path is too long for the control socket in it. */
    public static StateFolderException pathTooLong(String message) {
        return new StateFolderException(ErrorCode.STATE_PATH_TOO_LONG, message);
    }

    @Override
    public ErrorCode code() {
        return code;
    }
}
