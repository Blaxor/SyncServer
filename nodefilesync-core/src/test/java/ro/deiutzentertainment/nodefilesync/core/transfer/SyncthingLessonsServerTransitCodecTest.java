package ro.deiutzentertainment.nodefilesync.core.transfer;

import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Transit compression of chunks: exact round trips and bounded output. */
class SyncthingLessonsServerTransitCodecTest {

    private static byte[] random(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    @Test
    void chunksAroundBufferAndMaximumSizesRoundTripExactly() {
        int max = ChunkerVersion.current().maxChunkSize();
        int[] sizes = {0, 1, 2, 4_095, 4_096, 4_097, 65_535, 65_536, 65_537, max - 1, max};
        for (int size : sizes) {
            byte[] random = random(size, size);
            byte[] zeros = new byte[size];
            assertArrayEquals(random, TransitCodec.decompress(TransitCodec.compress(random), max), "random " + size);
            assertArrayEquals(zeros, TransitCodec.decompress(TransitCodec.compress(zeros), max), "zeros " + size);
        }
    }

    @Test
    void incompressibleDataGrowsByAtMostAFewPercent() {
        byte[] data = random(1_000_000, 1);

        byte[] packed = TransitCodec.compress(data);

        assertTrue(packed.length < data.length * 1.01 + 64, "compressed size " + packed.length);
        assertArrayEquals(data, TransitCodec.decompress(packed, data.length));
    }

    @Test
    void declaredSizeAboveTheLimitIsRefusedWithoutDecompressing() {
        byte[] packed = TransitCodec.compress(new byte[500_000]);

        assertThrows(TransitCodec.TransitSizeLimitExceededException.class, () -> TransitCodec.decompress(packed, 1_000));
    }

    @Test
    void truncatedOrGarbageFramesAreReportedAsCorrupted() {
        byte[] packed = TransitCodec.compress(random(50_000, 2));

        byte[] truncated = Arrays.copyOf(packed, packed.length / 2);
        byte[] garbage = random(300, 3);

        assertThrows(TransitCodec.CorruptedTransitDataException.class, () -> TransitCodec.decompress(truncated, 100_000));
        assertThrows(TransitCodec.CorruptedTransitDataException.class, () -> TransitCodec.decompress(garbage, 100_000));
    }

    @Test
    void flippedBitInTheFrameIsDetected() {
        byte[] packed = TransitCodec.compress(random(50_000, 4));
        packed[packed.length / 2] ^= 0x01;

        assertThrows(RuntimeException.class, () -> TransitCodec.decompress(packed, 100_000));
    }
}
