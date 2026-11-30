package ro.deiutzentertainment.nodefilesync.core.chunk;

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
        if (data.length == 0) {
            return chunks;
        }

        int min = version.minChunkSize();
        int avg = version.averageChunkSize();
        int max = version.maxChunkSize();
        int maskSmall = maskForSize(avg * 2); // stricter (more bits) below the midpoint
        int maskLarge = maskForSize(avg / 2); // looser (fewer bits) above the midpoint
        int midpoint = avg;

        int start = 0;
        int n = data.length;
        while (start < n) {
            int remaining = n - start;
            if (remaining <= min) {
                chunks.add(hashChunk(data, start, remaining));
                break;
            }

            int limit = Math.min(remaining, max);
            long hash = 0L;
            int cut = limit; // default: cut at max if no boundary found
            int i = min;
            while (i < limit) {
                hash = (hash << 1) + GEAR[data[start + i] & 0xFF];
                int mask = (i < midpoint) ? maskSmall : maskLarge;
                if ((hash & mask) == 0) {
                    cut = i + 1;
                    break;
                }
                i++;
            }

            chunks.add(hashChunk(data, start, cut));
            start += cut;
        }
        return chunks;
    }

    private Chunk hashChunk(byte[] data, int offset, int length) {
        byte[] digest = sha256(data, offset, length);
        return new Chunk(digest, offset, length);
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
