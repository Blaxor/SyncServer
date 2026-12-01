package ro.deiutzentertainment.nodefilesync.core.apply;

/** The file on disk no longer matches the (size, mtime) it had when it was scanned, so
 * applying the incoming version would silently discard a local edit nobody has seen yet. */
public class TargetChangedSinceScanException extends RuntimeException {

    public TargetChangedSinceScanException(String relativePath) {
        super(relativePath + " changed on disk since it was scanned; refusing to overwrite it");
    }
}
