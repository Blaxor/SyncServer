package ro.deiutzentertainment.nodefilesync.core.chunk;

import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkIndexTest {

    @org.junit.jupiter.api.io.TempDir
    Path root;

    @Test
    void locatesEveryChunkOfAFileAtItsRealOffset() throws IOException {
        byte[] data = new byte[3 * 1024 * 1024];
        new Random(5).nextBytes(data);
        Files.write(root.resolve("save.dat"), data);

        TMetadata manifest = new ManifestBuilder(root).build();
        ChunkIndex index = ChunkIndex.build(manifest, ChunkerVersion.current());

        List<Chunk> chunks = new FastCdcChunker(ChunkerVersion.current()).chunk(data);
        for (Chunk c : chunks) {
            List<ChunkIndex.Location> locations = index.locate(c.hexId());
            assertTrue(locations.stream().anyMatch(l -> l.folderPath().equals("save.dat")
                    && l.offset() == c.offset() && l.length() == c.length()));
        }
    }

    @Test
    void unknownChunkerVersionIsRefused() throws IOException {
        Files.write(root.resolve("a.txt"), "hello".getBytes());
        TMetadata manifest = new ManifestBuilder(root).build();
        TMetadata tampered = manifest.toBuilder().setChunkerVersion(manifest.getChunkerVersion() + 1).build();
        assertThrows(ChunkerVersionMismatchException.class, () -> ChunkIndex.build(tampered, ChunkerVersion.current()));
    }

    @Test
    void unknownChunkIsNotFound() throws IOException {
        Files.write(root.resolve("a.txt"), "hello".getBytes());
        TMetadata manifest = new ManifestBuilder(root).build();
        ChunkIndex index = ChunkIndex.build(manifest, ChunkerVersion.current());
        assertEquals(List.of(), index.locate("deadbeef"));
        assertEquals(false, index.contains("deadbeef"));
    }
}
