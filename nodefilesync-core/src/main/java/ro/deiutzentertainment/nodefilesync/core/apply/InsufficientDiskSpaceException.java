package ro.deiutzentertainment.nodefilesync.core.apply;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.util.Locale;

/** Ran out of disk space while assembling a file. Chunks already verified and staged in the
 * temp area are left in place (design doc: "preserving verified chunks") so a retry does not
 * redo that work once space is freed. */
public class InsufficientDiskSpaceException extends RuntimeException {

    public InsufficientDiskSpaceException(IOException cause) {
        super("not enough disk space to assemble the file", cause);
    }

    /** True if the error says the disk is full. Paths are ignored, because a folder may be named "workspace". */
    public static boolean isFullDisk(IOException e) {
        String reason = e instanceof FileSystemException fileError ? fileError.getReason() : e.getMessage();
        return reason != null && reason.toLowerCase(Locale.ROOT).contains("space");
    }
}
