package ro.deiutzentertainment.nodefilesync.core.chunk;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

/**
 * Content-defined chunking (FastCDC-style): cut points are found from a rolling "gear" hash
 * of the content itself, so inserting or deleting bytes anywhere in a file shifts only the
 * chunk boundaries near that edit -- every other chunk, and its SHA-256 id, stays identical.
 * This is what makes the design doc's "inserting bytes in a large file changes only nearby
 * chunks" done-criterion possible; fixed-size chunking cannot do it (an insertion shifts
 * every following fixed-size boundary).
 *
 * <p>Normalized chunking (FastCDC's NC level 2): a stricter mask is used for the part of the
 * window below the average size, and a looser mask above it, so cut points cluster near the
 * average instead of spreading geometrically. {@link ChunkerVersion} fixes min/avg/max sizes.
 */
public final class FastCdcChunker {

    // Fixed, deterministic 256-entry "gear" table (not a true FastCDC table value-for-value,
    // but built the same way: a reproducible pseudo-random 64-bit value per byte value, which
    // is all the algorithm requires of it). Deterministic so the same bytes always cut at the
    // same points, on any machine, any run -- required for chunk ids to be comparable at all.
    private static final long[] GEAR = buildGearTable();

    private final ChunkerVersion version;

    public FastCdcChunker(ChunkerVersion version) {
        this.version = version;
    }

    /** Splits {@code data} into content-defined chunks per this chunker's version, hashing
     * each with SHA-256. */
    public List<Chunk> chunk(byte[] data) {
        List<Chunk> chunks = new ArrayList<>();
        int start = 0;
        while (start < data.length) {
            int cut = cutLength(data, start, data.length - start);
            chunks.add(new Chunk(sha256(data, start, cut), start, cut));
            start += cut;
        }
        return chunks;
    }

    /** Splits the bytes read from {@code in} into the same chunks {@link #chunk(byte[])} gives for
     * those bytes, holding at most two maximum-size chunks in memory. Does not close the stream. */
    public List<Chunk> chunk(InputStream in) throws IOException {
        List<Chunk> chunks = new ArrayList<>();
        int max = version.maxChunkSize();
        byte[] buf = new byte[max * 2];
        int pos = 0;
        int end = 0;
        long offset = 0;
        boolean eof = false;
        while (true) {
            if (!eof && end - pos < max) {
                System.arraycopy(buf, pos, buf, 0, end - pos);
                end -= pos;
                pos = 0;
                while (end < buf.length) {
                    int n = in.read(buf, end, buf.length - end);
                    if (n < 0) {
                        eof = true;
                        break;
                    }
                    end += n;
                }
            }
            if (pos == end) {
                return chunks;
            }
            int cut = cutLength(buf, pos, end - pos);
            chunks.add(new Chunk(sha256(buf, pos, cut), offset, cut));
            pos += cut;
            offset += cut;
        }
    }

    /** Length of the chunk that starts at {@code start}, where {@code remaining} is either every byte
     * left in the input or at least one maximum-size chunk of it. */
    private int cutLength(byte[] data, int start, int remaining) {
        int min = version.minChunkSize();
        if (remaining <= min) {
            return remaining;
        }
        int avg = version.averageChunkSize();
        int maskSmall = maskForSize(avg * 2); // stricter (more bits) below the midpoint
        int maskLarge = maskForSize(avg / 2); // looser (fewer bits) above the midpoint
        int limit = Math.min(remaining, version.maxChunkSize());
        long hash = 0L;
        for (int i = min; i < limit; i++) {
            hash = (hash << 1) + GEAR[data[start + i] & 0xFF];
            int mask = (i < avg) ? maskSmall : maskLarge;
            if ((hash & mask) == 0) {
                return i + 1;
            }
        }
        return limit; // no boundary found: cut at the maximum
    }

    private static byte[] sha256(byte[] data, int offset, int length) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(data, offset, length);
            return md.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /** Smallest power-of-two-minus-one bitmask whose low-bit count makes an average cut
     * interval of approximately {@code targetAverage} bytes (bits = log2(targetAverage)). */
    private static int maskForSize(int targetAverage) {
        int bits = Math.max(1, 31 - Integer.numberOfLeadingZeros(Math.max(2, targetAverage)));
        return (1 << bits) - 1;
    }

    private static long[] buildGearTable() {
        long[] table = new long[256];
        long state = 0x9E3779B97F4A7C15L; // fixed seed: splitmix64
        for (int i = 0; i < 256; i++) {
            state += 0x9E3779B97F4A7C15L;
            long z = state;
            z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
            z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
            z = z ^ (z >>> 31);
            table[i] = z;
        }
        return table;
    }
}
