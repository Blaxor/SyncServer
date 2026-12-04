package ro.deiutzentertainment.nodefilesync.core.apply;

/** Every chunk hashed correctly on its own, but the concatenated file does not hash to the
 * manifest's expected file checksum (e.g. chunks arrived in the wrong order). */
public class AssembledFileHashMismatchException extends RuntimeException {

    public AssembledFileHashMismatchException(String relativePath) {
        super("assembled file " + relativePath + " does not match its expected checksum");
    }
}
