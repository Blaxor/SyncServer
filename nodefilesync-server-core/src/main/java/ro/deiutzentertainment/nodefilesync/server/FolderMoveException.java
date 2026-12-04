package ro.deiutzentertainment.nodefilesync.server;

/** A folder move was refused or failed; the share stays where it was. */
public final class FolderMoveException extends Exception {

    public FolderMoveException(String message) {
        super(message);
    }

    public FolderMoveException(String message, Throwable cause) {
        super(message, cause);
    }
}
