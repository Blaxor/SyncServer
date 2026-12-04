package ro.deiutzentertainment.nodefilesync.core.apply;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SyncthingLessonsAssemblerTest {

    private final FileAssembler assembler = new FileAssembler();

    @TempDir
    Path tmp;

    private static IncomingChunk goodChunk(String content) throws Exception {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        byte[] hash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
        StringBuilder sb = new StringBuilder();
        for (byte b : hash) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return new IncomingChunk(sb.toString(), bytes);
    }

    @Test
    void parentSegmentsAndAbsolutePathsAreRejected() throws IOException {
        Path folder = Files.createDirectories(tmp.resolve("folder"));
        Path temp = tmp.resolve("temp");
        for (String bad : new String[]{"../escape.txt", "a/../../escape.txt", "/etc/escape.txt", "", "."}) {
            assertThrows(UnsafeRelativePathException.class,
                    () -> assembler.apply(folder, temp, bad, List.of(), PreviousFileState.none()), bad);
        }
        assertFalse(Files.exists(tmp.resolve("escape.txt")));
    }

    @Test
    void corruptChunkFailsOnceAndLeavesNoTargetFile() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("folder"));
        Path temp = tmp.resolve("temp");
        IncomingChunk good = goodChunk("good");
        IncomingChunk corrupt = new IncomingChunk(good.hexId(), "tampered".getBytes(StandardCharsets.UTF_8));

        assertThrows(ChunkHashMismatchException.class,
                () -> assembler.apply(folder, temp, "f.txt", List.of(corrupt), PreviousFileState.none()));

        assertFalse(Files.exists(folder.resolve("f.txt")));
        try (var left = Files.list(folder)) {
            assertEquals(0, left.count());
        }
    }

    @Test
    void zeroChunkFileAssemblesToAnEmptyFile() throws Exception {
        Path folder = Files.createDirectories(tmp.resolve("folder"));
        byte[] emptyHash = java.security.MessageDigest.getInstance("SHA-256").digest(new byte[0]);

        assembler.apply(folder, tmp.resolve("temp"), "empty.txt", List.of(), emptyHash, PreviousFileState.none());

        assertEquals(0, Files.size(folder.resolve("empty.txt")));
    }
}
