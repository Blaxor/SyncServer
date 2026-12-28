package ro.deiutzentertainment.nodefilesync.core.peer;

import java.util.Collection;
import java.util.Optional;
import java.util.Set;

/**
 * Somewhere chunks can be fetched from: the server or another device. Its methods are called from
 * several threads at once, and an interrupt means that the answer is not needed any more.
 */
public interface ChunkSource {

    /** The name shown to people. */
    String name();

    /** Which of the given chunks this source holds now. */
    Set<String> held(Collection<String> chunkIds) throws Exception;

    /** The bytes of one chunk, or empty when the source no longer holds it. */
    Optional<byte[]> fetch(String chunkId) throws Exception;
}
