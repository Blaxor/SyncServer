package ro.deiutzentertainment.nodefilesync.core.apply;

/**
 * The (size, mtime) a target file had when it was scanned, used to detect a local edit that
 * happened after the scan but before the incoming version is applied. Absent (use
 * {@link #none()}) when the target is expected not to exist yet.
 */
public record PreviousFileState(boolean existed, long size, long modifiedTimeMillis) {

    public static PreviousFileState none() {
        return new PreviousFileState(false, 0, 0);
    }
}
