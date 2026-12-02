package ro.deiutzentertainment.nodefilesync.core.apply;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * One chunk to be written into an assembled file, in file order. Its bytes are read from
 * {@code source} only while the chunk is being written, so a file's chunks are never all held
 * in memory at once.
 *
 * @param hexId  the chunk id from the manifest (lower-case hex SHA-256, see {@code Chunk.hexId()})
 * @param source opens a fresh stream of the chunk's bytes each time it is called
 */
public record IncomingChunk(String hexId, Source source) {

    /** Opens a stream of a chunk's bytes; the caller closes it. */
    @FunctionalInterface
    public interface Source {
        InputStream open() throws IOException;
    }

    /** A chunk whose bytes are already in memory. */
    public IncomingChunk(String hexId, byte[] bytes) {
        this(hexId, () -> new ByteArrayInputStream(bytes));
    }
}
