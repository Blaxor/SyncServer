package ro.deiutzentertainment.nodefilesync.core.datastorage;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

/**
 * Thrown when the state folder's exclusive lock is held by another process (or thread) and stays
 * held for the whole wait window. Per the v1 design (section 5, "One writer"): a command waits up
 * to 30 seconds for a busy lock, then changes nothing and fails.
 */
public class LockTimeoutException extends Exception implements CodedError {
    public LockTimeoutException(String message) {
        super(message);
    }

    @Override
    public ErrorCode code() {
        return ErrorCode.STATE_LOCKED;
    }
}
