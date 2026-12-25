package ro.deiutzentertainment.nodefilesync.core.chunk;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * One content-defined chunk produced by {@link FastCdcChunker}.
 *
 * @param hash   SHA-256 digest of the chunk's bytes (raw, 32 bytes)
 * @param offset byte offset of this chunk within the file it was cut from
 * @param length chunk length in bytes
 */
public record Chunk(byte[] hash, long offset, long length) {

    /** Lower-case hex encoding of {@link #hash()}, used as the chunk id everywhere else
     * (manifest entries, the chunk index, transfer requests). */
    public String hexId() {
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    /** The chunk id of the given bytes, for checking that a received chunk is the one asked for. */
    public static String idOf(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
