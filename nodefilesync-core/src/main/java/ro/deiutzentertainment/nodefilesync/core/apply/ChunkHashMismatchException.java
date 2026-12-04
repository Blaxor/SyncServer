package ro.deiutzentertainment.nodefilesync.core.apply;

/** A chunk's received bytes do not hash to the id/hash the manifest promised for it. */
public class ChunkHashMismatchException extends RuntimeException {

    public ChunkHashMismatchException(String chunkHexId) {
        super("chunk " + chunkHexId + " did not hash to its expected id");
    }
}
