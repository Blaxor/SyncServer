package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

/** Enrollment was refused; nothing was changed. */
public final class EnrollmentException extends Exception implements CodedError {

    private final ErrorCode code;

    public EnrollmentException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    @Override
    public ErrorCode code() {
        return code;
    }
}
