package ro.deiutzentertainment.nodefilesync.core.apply;

/**
 * One chunk to be written into an assembled file, in file order.
 *
 * @param hexId the chunk id from the manifest (lower-case hex SHA-256, see {@code Chunk.hexId()})
 * @param bytes the chunk's actual bytes, from the network or from an existing local file
 */
public record IncomingChunk(String hexId, byte[] bytes) {
}
