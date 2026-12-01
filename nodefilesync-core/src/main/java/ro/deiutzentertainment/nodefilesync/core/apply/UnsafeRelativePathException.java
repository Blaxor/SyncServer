package ro.deiutzentertainment.nodefilesync.core.apply;

/** A relative path from a manifest/transfer that would write outside the folder root. */
public class UnsafeRelativePathException extends RuntimeException {

    public UnsafeRelativePathException(String relativePath) {
        super("unsafe relative path: " + relativePath);
    }
}
