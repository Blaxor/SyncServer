package ro.deiutzentertainment.nodefilesync.core.chunk;

import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsChunkingTest {

    private static final ChunkerVersion V = ChunkerVersion.current();

    @TempDir
    Path root;

    private static byte[] random(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    @Test
    void emptyAndOneByteInputsChunkCorrectly() throws IOException {
        FastCdcChunker chunker = new FastCdcChunker(V);
        assertEquals(0, chunker.chunk(new byte[0]).size());
        assertEquals(0, chunker.chunk(new ByteArrayInputStream(new byte[0])).size());
        List<Chunk> one = chunker.chunk(new ByteArrayInputStream(new byte[]{42}));
        assertEquals(1, one.size());
        assertEquals(1, one.get(0).length());
        assertEquals(0, one.get(0).offset());
    }

    @Test
    void inputsAtExactChunkSizeBoundariesCoverEveryByteOnce() throws IOException {
        FastCdcChunker chunker = new FastCdcChunker(V);
        int[] sizes = {V.minChunkSize(), V.minChunkSize() + 1, V.maxChunkSize(), V.maxChunkSize() + 1,
                V.maxChunkSize() * 2, V.maxChunkSize() * 3 + 7};
        for (int size : sizes) {
            byte[] data = random(size, size);
            List<Chunk> chunks = chunker.chunk(new ByteArrayInputStream(data));
            long next = 0;
            for (Chunk c : chunks) {
                assertEquals(next, c.offset(), "size " + size);
                next += c.length();
            }
            assertEquals(size, next, "size " + size);
            assertEquals(chunks.stream().map(Chunk::hexId).toList(),
                    chunker.chunk(data).stream().map(Chunk::hexId).toList(), "size " + size);
        }
    }

    @Test
    void everyChunkButTheLastIsWithinTheVersionLimits() throws IOException {
        List<Chunk> chunks = new FastCdcChunker(V).chunk(new ByteArrayInputStream(random(3_000_000, 11)));
        for (int i = 0; i < chunks.size() - 1; i++) {
            long len = chunks.get(i).length();
            assertTrue(len >= V.minChunkSize() && len <= V.maxChunkSize(), "chunk " + i + " has length " + len);
        }
        assertTrue(chunks.get(chunks.size() - 1).length() <= V.maxChunkSize());
    }

    @Test
    void streamingMoreThanTwoGiBKeepsLongOffsetsAndBoundedMemory() throws IOException {
        long total = (2L << 30) + 5_000_003L;
        InputStream generated = new InputStream() {
            private long served;
            private final Random rnd = new Random(1);

            @Override
            public int read() {
                return served < total ? (int) (served++ & 0x7F) : -1;
            }

            @Override
            public int read(byte[] b, int off, int len) {
                if (served >= total) {
                    return -1;
                }
                int n = (int) Math.min(len, total - served);
                for (int i = 0; i < n; i++) {
                    b[off + i] = (byte) rnd.nextInt();
                }
                served += n;
                return n;
            }
        };
        List<Chunk> chunks = new FastCdcChunker(V).chunk(generated);

        Chunk last = chunks.get(chunks.size() - 1);
        assertEquals(total, last.offset() + last.length());
        assertTrue(last.offset() > Integer.MAX_VALUE);
        long next = 0;
        for (Chunk c : chunks) {
            assertEquals(next, c.offset());
            next += c.length();
        }
    }

    @Test
    void oneByteOverwriteChangesAtMostTwoChunks() throws IOException {
        byte[] data = random(3_000_000, 5);
        Path f = root.resolve("big.bin");
        Files.write(f, data);
        List<String> before = ids(new ManifestBuilder(root).build());

        try (RandomAccessFile raf = new RandomAccessFile(f.toFile(), "rw")) {
            raf.seek(1_500_000);
            raf.write(data[1_500_000] ^ 0x55);
        }
        List<String> after = ids(new ManifestBuilder(root).build());

        Set<String> known = new HashSet<>(before);
        long changed = after.stream().filter(id -> !known.contains(id)).count();
        assertTrue(changed >= 1 && changed <= 2, "changed chunks: " + changed + " of " + after.size());
    }

    @Test
    void insertionAtTheStartLeavesMostChunksUnchanged() throws IOException {
        byte[] data = random(3_000_000, 9);
        Path f = root.resolve("big.bin");
        Files.write(f, data);
        List<String> before = ids(new ManifestBuilder(root).build());

        byte[] longer = new byte[data.length + 100];
        System.arraycopy(random(100, 77), 0, longer, 0, 100);
        System.arraycopy(data, 0, longer, 100, data.length);
        Files.write(f, longer);
        List<String> after = ids(new ManifestBuilder(root).build());

        Set<String> known = new HashSet<>(before);
        long changed = after.stream().filter(id -> !known.contains(id)).count();
        assertTrue(changed <= 3, "changed chunks: " + changed + " of " + after.size());
    }

    @Test
    void chunkIndexPointsEveryChunkToBytesThatHashToItsId() throws Exception {
        byte[] shared = random(500_000, 21);
        Files.write(root.resolve("a.bin"), shared);
        Files.createDirectories(root.resolve("d"));
        Files.write(root.resolve("d/b.bin"), shared);
        TMetadata manifest = new ManifestBuilder(root).build();

        ChunkIndex index = ChunkIndex.build(manifest, V);

        for (var file : manifest.getFilesList()) {
            for (TFileChunkMetadata c : file.getChunksList()) {
                List<ChunkIndex.Location> locations = index.locate(c.getId());
                assertEquals(2, locations.size(), "identical files share each chunk");
                for (ChunkIndex.Location l : locations) {
                    byte[] bytes = new byte[(int) l.length()];
                    try (RandomAccessFile raf = new RandomAccessFile(root.resolve(l.folderPath()).toFile(), "r")) {
                        raf.seek(l.offset());
                        raf.readFully(bytes);
                    }
                    assertEquals(c.getId(), hex(MessageDigest.getInstance("SHA-256").digest(bytes)));
                }
            }
        }
    }

    @Test
    void manifestWithADifferentChunkerVersionIsRefusedAndNamesBothVersions() {
        TMetadata other = TMetadata.newBuilder().setChunkerVersion(V.id() + 41).setCheckSum(ByteString.EMPTY).build();
        ChunkerVersionMismatchException e = assertThrows(ChunkerVersionMismatchException.class,
                () -> ChunkIndex.build(other, V));
        assertTrue(e.getMessage().contains(String.valueOf(V.id())));
        assertTrue(e.getMessage().contains(String.valueOf(V.id() + 41)));
        assertThrows(ChunkerVersionMismatchException.class, () -> ChunkerVersion.fromId(V.id() + 41));
    }

    private static List<String> ids(TMetadata m) {
        return m.getFilesList().stream().flatMap(f -> f.getChunksList().stream()).map(TFileChunkMetadata::getId)
                .collect(Collectors.toList());
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }
}
