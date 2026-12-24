package ro.deiutzentertainment.nodefilesync.core.datastorage;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

/**
 * Unchecked wrapper for {@link LockTimeoutException}, thrown by {@link ApplicationDataHelper}
 * when a mutation could not get the state lock within the wait window. Per the v1 design: the
 * command changes nothing and fails.
 */
public class StateLockedException extends RuntimeException implements CodedError {
    public StateLockedException(String message, Throwable cause) {
        super(message, cause);
    }

    @Override
    public ErrorCode code() {
        return ErrorCode.STATE_LOCKED;
    }
}
