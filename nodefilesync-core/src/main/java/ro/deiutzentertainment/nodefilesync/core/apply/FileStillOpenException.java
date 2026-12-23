package ro.deiutzentertainment.nodefilesync.core.apply;

import java.nio.file.AccessDeniedException;

/** The target file could not be replaced on any retry, so the apply gave up. */
public class FileStillOpenException extends RuntimeException {

    public FileStillOpenException(String relativePath, int attempts, Throwable cause) {
        super(describe(relativePath, attempts, cause), cause);
    }

    /** A plain access-denied error is a permission problem; any other failure is a file held open by another process. */
    private static String describe(String relativePath, int attempts, Throwable cause) {
        if (cause instanceof AccessDeniedException) {
            return relativePath + ": permission denied after " + attempts + " attempts";
        }
        return relativePath + " is still held open after " + attempts + " attempts";
    }
}
