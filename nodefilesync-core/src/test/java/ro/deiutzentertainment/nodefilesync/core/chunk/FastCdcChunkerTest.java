package ro.deiutzentertainment.nodefilesync.core.chunk;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FastCdcChunkerTest {

    private static byte[] randomBytes(int size, long seed) {
        byte[] data = new byte[size];
        new Random(seed).nextBytes(data);
        return data;
    }

    @Test
    void reassemblingChunksReproducesTheOriginalBytes() {
        byte[] data = randomBytes(5 * 1024 * 1024, 1);
        List<Chunk> chunks = new FastCdcChunker(ChunkerVersion.V1).chunk(data);

        long total = chunks.stream().mapToLong(Chunk::length).sum();
        assertEquals(data.length, total);

        long offset = 0;
        for (Chunk c : chunks) {
            assertEquals(offset, c.offset());
            offset += c.length();
        }
    }

    @Test
    void chunkSizesStayWithinTheConfiguredLimits() {
        byte[] data = randomBytes(8 * 1024 * 1024, 2);
        List<Chunk> chunks = new FastCdcChunker(ChunkerVersion.V1).chunk(data);

        for (int i = 0; i < chunks.size(); i++) {
            Chunk c = chunks.get(i);
            assertTrue(c.length() <= ChunkerVersion.V1.maxChunkSize(),
                    "chunk " + i + " exceeds max size: " + c.length());
            // The very last chunk of a file may be shorter than min (it is whatever is left).
            if (i < chunks.size() - 1) {
                assertTrue(c.length() >= ChunkerVersion.V1.minChunkSize(),
                        "chunk " + i + " below min size: " + c.length());
            }
        }
    }

    @Test
    void emptyInputProducesNoChunks() {
        assertEquals(List.of(), new FastCdcChunker(ChunkerVersion.V1).chunk(new byte[0]));
    }

    @Test
    void insertingBytesInALargeFileChangesOnlyNearbyChunks() {
        // Content-defined chunking must localize the effect of an edit to the chunks
        // touching it, unlike fixed-size chunking where every following boundary shifts.
        byte[] original = randomBytes(20 * 1024 * 1024, 42);
        FastCdcChunker chunker = new FastCdcChunker(ChunkerVersion.V1);
        List<Chunk> before = chunker.chunk(original);

        int insertPoint = 10 * 1024 * 1024; // well inside the file, away from both ends
        byte[] inserted = randomBytes(777, 99); // not a boundary-friendly multiple of anything
        byte[] modified = new byte[original.length + inserted.length];
        System.arraycopy(original, 0, modified, 0, insertPoint);
        System.arraycopy(inserted, 0, modified, insertPoint, inserted.length);
        System.arraycopy(original, insertPoint, modified, insertPoint + inserted.length, original.length - insertPoint);

        List<Chunk> after = chunker.chunk(modified);

        List<String> beforeHashes = before.stream().map(Chunk::hexId).collect(Collectors.toList());
        List<String> afterHashes = after.stream().map(Chunk::hexId).collect(Collectors.toList());

        // The chunk lists must resynchronize away from the edit: a long run of identical
        // chunk hashes at the start (content before the insertion) and another long run at
        // the end (content after the insertion, which CDC re-finds the same cut points in,
        // unlike fixed-size chunking). Only a handful of chunks in between -- those actually
        // touching the inserted bytes -- may differ.
        int commonPrefix = 0;
        while (commonPrefix < beforeHashes.size() && commonPrefix < afterHashes.size()
                && beforeHashes.get(commonPrefix).equals(afterHashes.get(commonPrefix))) {
            commonPrefix++;
        }
        int commonSuffix = 0;
        while (commonSuffix < beforeHashes.size() - commonPrefix && commonSuffix < afterHashes.size() - commonPrefix
                && beforeHashes.get(beforeHashes.size() - 1 - commonSuffix)
                        .equals(afterHashes.get(afterHashes.size() - 1 - commonSuffix))) {
            commonSuffix++;
        }

        int changedInBefore = beforeHashes.size() - commonPrefix - commonSuffix;
        int changedInAfter = afterHashes.size() - commonPrefix - commonSuffix;

        assertTrue(commonPrefix > 2, "expected several unaffected chunks before the edit, got prefix=" + commonPrefix);
        assertTrue(commonSuffix > 2, "expected several unaffected chunks after the edit, got suffix=" + commonSuffix);
        assertTrue(changedInBefore <= 5 && changedInAfter <= 5,
                "too many chunks changed: changedInBefore=" + changedInBefore + " changedInAfter=" + changedInAfter
                        + " (prefix=" + commonPrefix + " suffix=" + commonSuffix + ")");
    }

    @Test
    void readingFromAStreamGivesTheSameChunksAsReadingFromMemory() throws Exception {
        FastCdcChunker chunker = new FastCdcChunker(ChunkerVersion.V1);
        for (int size : new int[]{0, 1, 1000, 3 * 1024 * 1024 + 17}) {
            byte[] data = randomBytes(size, size);
            List<Chunk> fromMemory = chunker.chunk(data);

            List<Chunk> fromStream = chunker.chunk(new java.io.ByteArrayInputStream(data));
            List<Chunk> fromTrickle = chunker.chunk(new java.io.FilterInputStream(new java.io.ByteArrayInputStream(data)) {
                @Override
                public int read(byte[] b, int off, int len) throws java.io.IOException {
                    return super.read(b, off, Math.min(len, 7));
                }
            });

            for (List<Chunk> other : List.of(fromStream, fromTrickle)) {
                assertEquals(fromMemory.size(), other.size(), "size " + size);
                for (int i = 0; i < fromMemory.size(); i++) {
                    assertEquals(fromMemory.get(i).hexId(), other.get(i).hexId());
                    assertEquals(fromMemory.get(i).offset(), other.get(i).offset());
                    assertEquals(fromMemory.get(i).length(), other.get(i).length());
                }
            }
        }
    }

    @Test
    void sameContentAlwaysProducesTheSameChunkBoundaries() {
        byte[] data = randomBytes(2 * 1024 * 1024, 7);
        List<Chunk> first = new FastCdcChunker(ChunkerVersion.V1).chunk(data);
        List<Chunk> second = new FastCdcChunker(ChunkerVersion.V1).chunk(data.clone());
        assertEquals(
                first.stream().map(Chunk::hexId).collect(Collectors.toList()),
                second.stream().map(Chunk::hexId).collect(Collectors.toList()));
    }
}
