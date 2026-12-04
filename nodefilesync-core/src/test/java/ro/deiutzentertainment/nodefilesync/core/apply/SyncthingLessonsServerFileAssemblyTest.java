package ro.deiutzentertainment.nodefilesync.core.apply;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Assembling a file from verified chunks and replacing the target only when everything checks out. */
class SyncthingLessonsServerFileAssemblyTest {

    @TempDir
    Path tmp;

    private Path root;
    private Path scratch;
    private final FileAssembler assembler = new FileAssembler();

    @BeforeEach
    void setUp() throws IOException {
        root = Files.createDirectories(tmp.resolve("root"));
        scratch = Files.createDirectories(tmp.resolve("scratch"));
    }

    private static byte[] random(int size, long seed) {
        byte[] b = new byte[size];
        new Random(seed).nextBytes(b);
        return b;
    }

    private static byte[] sha(byte[]... parts) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        for (byte[] p : parts) {
            d.update(p);
        }
        return d.digest();
    }

    private static String hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(sha(bytes));
    }

    private long leftovers() throws IOException {
        try (Stream<Path> s = Files.list(scratch)) {
            return s.filter(p -> p.getFileName().toString().endsWith(".part")
                    || p.getFileName().toString().startsWith("assemble-")).count();
        }
    }

    @Test
    void zeroFilledChunkClaimingAnotherIdIsRejectedAndNothingIsWritten() throws Exception {
        byte[] real = random(5_000, 1);
        IncomingChunk fake = new IncomingChunk(hex(real), new byte[5_000]);

        assertThrows(ChunkHashMismatchException.class,
                () -> assembler.apply(root, scratch, "a.bin", List.of(fake), PreviousFileState.none()));

        assertFalse(Files.exists(root.resolve("a.bin")));
        assertEquals(0, leftovers());
    }

    @Test
    void sourceThatFailsMidReadLeavesTheExistingFileAndNoScratchFiles() throws Exception {
        Path target = root.resolve("a.bin");
        Files.writeString(target, "old");
        PreviousFileState before = new PreviousFileState(true, 3, Files.getLastModifiedTime(target).toMillis());
        byte[] data = random(100_000, 2);
        IncomingChunk.Source broken = () -> new InputStream() {
            private int sent;

            @Override
            public int read() throws IOException {
                if (sent++ > 1_000) {
                    throw new IOException("connection reset");
                }
                return 1;
            }
        };

        assertThrows(IOException.class,
                () -> assembler.apply(root, scratch, "a.bin", List.of(new IncomingChunk(hex(data), broken)), before));

        assertEquals("old", Files.readString(target));
        assertEquals(0, leftovers());
    }

    @Test
    void wholeFileHashMismatchKeepsTheOldFileInPlace() throws Exception {
        Path target = root.resolve("a.bin");
        Files.writeString(target, "old");
        PreviousFileState before = new PreviousFileState(true, 3, Files.getLastModifiedTime(target).toMillis());
        byte[] one = random(3_000, 3);
        byte[] two = random(3_000, 4);

        assertThrows(AssembledFileHashMismatchException.class, () -> assembler.apply(root, scratch, "a.bin",
                List.of(new IncomingChunk(hex(one), one), new IncomingChunk(hex(two), two)),
                sha(two, one), before));

        assertEquals("old", Files.readString(target));
        assertEquals(0, leftovers());
    }

    @Test
    void matchingWholeFileHashAssemblesChunksInOrder() throws Exception {
        byte[] one = random(3_000, 5);
        byte[] two = random(2_000, 6);

        assembler.apply(root, scratch, "sub/a.bin",
                List.of(new IncomingChunk(hex(one), one), new IncomingChunk(hex(two), two)),
                sha(one, two), PreviousFileState.none());

        byte[] expected = new byte[5_000];
        System.arraycopy(one, 0, expected, 0, 3_000);
        System.arraycopy(two, 0, expected, 3_000, 2_000);
        assertArrayEquals(expected, Files.readAllBytes(root.resolve("sub/a.bin")));
    }

    @Test
    void noChunksProduceAnEmptyFile() throws Exception {
        assembler.apply(root, scratch, "empty.txt", List.of(), sha(), PreviousFileState.none());

        assertTrue(Files.isRegularFile(root.resolve("empty.txt")));
        assertEquals(0, Files.size(root.resolve("empty.txt")));
    }

    @Test
    void sameChunkUsedTwiceInOneFileIsWrittenTwice() throws Exception {
        byte[] chunk = "abcdefgh".getBytes(StandardCharsets.UTF_8);
        IncomingChunk c = new IncomingChunk(hex(chunk), () -> new ByteArrayInputStream(chunk));

        assembler.apply(root, scratch, "twice.bin", List.of(c, c), sha(chunk, chunk), PreviousFileState.none());

        assertEquals("abcdefghabcdefgh", Files.readString(root.resolve("twice.bin")));
    }
}
