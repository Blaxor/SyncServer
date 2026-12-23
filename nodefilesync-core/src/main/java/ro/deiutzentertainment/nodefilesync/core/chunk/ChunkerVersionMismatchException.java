package ro.deiutzentertainment.nodefilesync.core.chunk;

import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

/** A manifest (or a chunk reference derived from one) names a chunker version this build
 * does not recognise, or that differs from the version this build writes. Per the design
 * doc (§3), a different chunker version is refused outright rather than reconciled. */
public class ChunkerVersionMismatchException extends RuntimeException implements CodedError {

    public ChunkerVersionMismatchException(int unknownVersionId) {
        super("Unknown or mismatched chunker version id " + unknownVersionId
                + "; this build writes version " + ChunkerVersion.current().id());
    }

    public ChunkerVersionMismatchException(int expectedVersionId, int actualVersionId) {
        super("Chunker version mismatch: expected " + expectedVersionId
                + " but manifest was built with " + actualVersionId);
    }

    @Override
    public ErrorCode code() {
        return ErrorCode.CHUNKER_VERSION;
    }
}
