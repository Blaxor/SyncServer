package ro.deiutzentertainment.nodefilesync.core.transfer;

import org.junit.jupiter.api.Test;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TransitCodecTest {

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void roundTripsArbitraryBytesAndTheHashTakenBeforeCompressionStillMatchesAfterDecompression() {
        byte[] original = new byte[64 * 1024];
        new Random(42).nextBytes(original);
        byte[] hashBeforeCompression = sha256(original);

        byte[] compressed = TransitCodec.compress(original);
        byte[] roundTripped = TransitCodec.decompress(compressed, original.length);

        assertArrayEquals(original, roundTripped);
        assertArrayEquals(hashBeforeCompression, sha256(roundTripped));
    }

    @Test
    void compressedFormIsSmallerForCompressibleData() {
        byte[] original = "x".repeat(100_000).getBytes();
        byte[] compressed = TransitCodec.compress(original);
        assertTrue(compressed.length < original.length,
                "a run of identical bytes must shrink under compression");
    }

    @Test
    void roundTripsEmptyData() {
        byte[] compressed = TransitCodec.compress(new byte[0]);
        assertArrayEquals(new byte[0], TransitCodec.decompress(compressed, 0));
    }

    @Test
    void decompressingDamagedDataIsRejected() {
        byte[] compressed = TransitCodec.compress("hello world".getBytes());
        byte[] damaged = Arrays.copyOf(compressed, compressed.length);
        damaged[damaged.length - 1] ^= 0xFF;

        assertThrows(TransitCodec.CorruptedTransitDataException.class,
                () -> TransitCodec.decompress(damaged, 64));
    }

    @Test
    void decompressingDataThatExceedsTheDeclaredLimitIsRejectedWithoutAllocatingIt() {
        byte[] original = new byte[10_000];
        new Random(7).nextBytes(original);
        byte[] compressed = TransitCodec.compress(original);

        assertThrows(TransitCodec.TransitSizeLimitExceededException.class,
                () -> TransitCodec.decompress(compressed, 1_000));
    }

    @Test
    void decompressingDataAtExactlyTheLimitSucceeds() {
        byte[] original = new byte[1_000];
        new Random(7).nextBytes(original);
        byte[] compressed = TransitCodec.compress(original);

        assertArrayEquals(original, TransitCodec.decompress(compressed, 1_000));
    }
}
