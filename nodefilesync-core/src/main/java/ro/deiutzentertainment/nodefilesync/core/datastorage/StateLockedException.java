package ro.deiutzentertainment.nodefilesync.core.datastorage;

/**
 * Unchecked wrapper for {@link LockTimeoutException}, thrown by {@link ApplicationDataHelper}
 * when a mutation could not get the state lock within the wait window. Per the v1 design: the
 * command changes nothing and fails.
 */
public class StateLockedException extends RuntimeException {
    public StateLockedException(String message, Throwable cause) {
        super(message, cause);
    }
}
