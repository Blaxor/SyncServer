package ro.deiutzentertainment.nodefilesync.core.apply;

import java.io.IOException;

/** Ran out of disk space while assembling a file. Chunks already verified and staged in the
 * temp area are left in place (design doc: "preserving verified chunks") so a retry does not
 * redo that work once space is freed. */
public class InsufficientDiskSpaceException extends RuntimeException {

    public InsufficientDiskSpaceException(IOException cause) {
        super("not enough disk space to assemble the file", cause);
    }
}
