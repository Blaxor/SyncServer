package ro.deiutzentertainment.nodefilesync.core.datastorage;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import java.io.IOException;
import java.io.UncheckedIOException;

/** A file or folder of the program's own state could not be read or written. */
public class StateFileException extends UncheckedIOException implements CodedError {

    private final ErrorCode code;

    private StateFileException(ErrorCode code, String message, IOException cause) {
        super(message, cause);
        this.code = code;
    }

    public static StateFileException unreadable(String message, IOException cause) {
        return new StateFileException(ErrorCode.STATE_FILE_UNREADABLE, message, cause);
    }

    public static StateFileException notWritable(String message, IOException cause) {
        return new StateFileException(ErrorCode.STATE_NOT_WRITABLE, message, cause);
    }

    @Override
    public ErrorCode code() {
        return code;
    }
}
