package ro.deiutzentertainment.nodefilesync.core.apply;

/** The target file is held open by another process on every retry, so the apply gave up. */
public class FileStillOpenException extends RuntimeException {

    public FileStillOpenException(String relativePath, int attempts, Throwable cause) {
        super(relativePath + " is still held open after " + attempts + " attempts", cause);
    }
}
