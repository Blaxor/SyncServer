package ro.deiutzentertainment.nodefilesync.core.chunk;

import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Chunk index lookups with empty entries, shared chunks, many readers and large manifests. */
class SyncthingLessonsChunkIndexTest {

    private static String hash(int n) {
        return String.format("%064x", n);
    }

    private static TFileMetadata file(String folder, String name, String... chunkIds) {
        TFileMetadata.Builder b = TFileMetadata.newBuilder()
                .setFolderPath(folder).setNameWithExtension(name).setEntryType(EEntryType.E_ENTRY_TYPE_FILE);
        for (String id : chunkIds) {
            b.addChunks(TFileChunkMetadata.newBuilder().setId(id).setLength(10));
        }
        return b.build();
    }

    private static TMetadata manifest(List<TFileMetadata> files) {
        return TMetadata.newBuilder().setChunkerVersion(ChunkerVersion.current().id()).addAllFiles(files).build();
    }

    @Test
    void aFileWithoutChunksAndAnEmptyManifestAddNothing() {
        ChunkIndex empty = ChunkIndex.build(manifest(List.of()), ChunkerVersion.current());
        assertEquals(0, empty.size());
        assertTrue(empty.locate(hash(1)).isEmpty());

        ChunkIndex index = ChunkIndex.build(manifest(List.of(file("", "empty.txt"))), ChunkerVersion.current());
        assertEquals(0, index.size());
        assertFalse(index.contains(""));
        assertTrue(index.locate("").isEmpty());
    }

    @Test
    void aChunkSharedByFilesAndRepeatedInOneFileKeepsEveryLocation() {
        TMetadata m = manifest(List.of(
                file("", "a.bin", hash(1), hash(2), hash(1)),
                file("sub", "b.bin", hash(1))));
        ChunkIndex index = ChunkIndex.build(m, ChunkerVersion.current());

        List<ChunkIndex.Location> locations = index.locate(hash(1));
        assertEquals(3, locations.size());
        assertTrue(locations.contains(new ChunkIndex.Location("a.bin", 0, 10)));
        assertTrue(locations.contains(new ChunkIndex.Location("a.bin", 20, 10)));
        assertTrue(locations.contains(new ChunkIndex.Location("sub/b.bin", 0, 10)));
        assertEquals(2, index.size());
    }

    @Test
    void aManifestFromAnotherChunkerVersionIsRefusedAndLeftAsItWas() {
        TMetadata other = manifest(List.of(file("", "a.bin", hash(1))))
                .toBuilder().setChunkerVersion(ChunkerVersion.current().id() + 7).build();
        TMetadata copy = other.toBuilder().build();
        assertThrows(ChunkerVersionMismatchException.class, () -> ChunkIndex.build(other, ChunkerVersion.current()));
        assertEquals(copy, other);
    }

    @Test
    void manyThreadsCanReadTheIndexAtTheSameTime() throws Exception {
        List<TFileMetadata> files = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            files.add(file("", "f" + i, hash(i), hash(i + 1000)));
        }
        ChunkIndex index = ChunkIndex.build(manifest(files), ChunkerVersion.current());
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
                List<Future<Boolean>> results = new ArrayList<>();
                for (int t = 0; t < 16; t++) {
                    results.add(pool.submit(() -> {
                        for (int i = 0; i < 500; i++) {
                            if (index.locate(hash(i)).size() != 1 || !index.contains(hash(i + 1000))) {
                                return false;
                            }
                        }
                        return true;
                    }));
                }
                for (Future<Boolean> r : results) {
                    assertTrue(r.get());
                }
            });
        }
    }

    @Test
    void lookupsInAManifestOfTensOfThousandsOfFilesStayFast() {
        List<TFileMetadata> files = new ArrayList<>();
        int fileCount = 30_000;
        for (int i = 0; i < fileCount; i++) {
            files.add(file("d" + (i % 100), "f" + i, hash(i * 3), hash(i * 3 + 1), hash(i * 3 + 2)));
        }
        TMetadata m = manifest(files);
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            ChunkIndex index = ChunkIndex.build(m, ChunkerVersion.current());
            assertEquals(fileCount * 3, index.size());
            for (int i = 0; i < fileCount * 3; i++) {
                assertEquals(1, index.locate(hash(i)).size());
            }
        });
    }
}
