package ro.deiutzentertainment.nodefilesync.core.chunk;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkerVersionTest {

    @Test
    void currentVersionRoundTripsThroughItsId() {
        assertEquals(ChunkerVersion.current(), ChunkerVersion.fromId(ChunkerVersion.current().id()));
    }

    @Test
    void unknownVersionIdIsRefused() {
        assertThrows(ChunkerVersionMismatchException.class, () -> ChunkerVersion.fromId(999));
    }

    @Test
    void sizesAreOrderedMinAverageMax() {
        for (ChunkerVersion v : ChunkerVersion.values()) {
            assertTrue(v.minChunkSize() < v.averageChunkSize());
            assertTrue(v.averageChunkSize() < v.maxChunkSize());
        }
    }
}
