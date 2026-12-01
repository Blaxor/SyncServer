package ro.deiutzentertainment.nodefilesync.core.apply;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileAssemblerTest {

    private final FileAssembler assembler = new FileAssembler();
    @TempDir
    Path tmp;
    private Path folderRoot;
    private Path tempDir;

    @BeforeEach
    void setUp() throws IOException {
        folderRoot = tmp.resolve("folder");
        tempDir = tmp.resolve("state-temp");
        Files.createDirectories(folderRoot);
    }

    private static IncomingChunk chunk(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return new IncomingChunk(hex(bytes), bytes);
    }

    private static byte[] fileHash(String... parts) {
        StringBuilder all = new StringBuilder();
        for (String p : parts) {
            all.append(p);
        }
        return sha256(all.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String hex(byte[] bytes) {
        byte[] hash = sha256(bytes);
        StringBuilder sb = new StringBuilder();
        for (byte b : hash) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void assemblesNewFileFromChunks() throws IOException {
        List<IncomingChunk> chunks = List.of(chunk("hello "), chunk("world"));
        assembler.apply(folderRoot, tempDir, "a/b.txt", chunks, fileHash("hello ", "world"), PreviousFileState.none());

        Path target = folderRoot.resolve("a/b.txt");
        assertEquals("hello world", Files.readString(target));
    }

    @Test
    void replacesExistingFileWhenPreviousStateMatches() throws IOException {
        Path target = folderRoot.resolve("f.txt");
        Files.writeString(target, "old content");
        long size = Files.size(target);
        long mtime = Files.getLastModifiedTime(target).toMillis();

        List<IncomingChunk> chunks = List.of(chunk("new content"));
        assembler.apply(folderRoot, tempDir, "f.txt", chunks, fileHash("new content"),
                new PreviousFileState(true, size, mtime));

        assertEquals("new content", Files.readString(target));
    }

    @Test
    void refusesToOverwriteFileChangedSinceScan() throws IOException {
        Path target = folderRoot.resolve("f.txt");
        Files.writeString(target, "old content");

        List<IncomingChunk> chunks = List.of(chunk("new content"));
        assertThrows(TargetChangedSinceScanException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", chunks, fileHash("new content"),
                new PreviousFileState(true, 999, 1)));

        assertEquals("old content", Files.readString(target));
    }

    @Test
    void refusesToCreateFileThatAlreadyExistsUnexpectedly() throws IOException {
        Path target = folderRoot.resolve("f.txt");
        Files.writeString(target, "surprise");

        List<IncomingChunk> chunks = List.of(chunk("new content"));
        assertThrows(TargetChangedSinceScanException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", chunks, fileHash("new content"), PreviousFileState.none()));
    }

    @Test
    void rejectsPathTraversalAboveFolderRoot() {
        List<IncomingChunk> chunks = List.of(chunk("x"));
        assertThrows(UnsafeRelativePathException.class, () -> assembler.apply(
                folderRoot, tempDir, "../escape.txt", chunks, fileHash("x"), PreviousFileState.none()));
    }

    @Test
    void rejectsAbsolutePath() {
        List<IncomingChunk> chunks = List.of(chunk("x"));
        assertThrows(UnsafeRelativePathException.class, () -> assembler.apply(
                folderRoot, tempDir, "/etc/passwd", chunks, fileHash("x"), PreviousFileState.none()));
    }

    @Test
    void rejectsPathThatEscapesThroughASymlinkedDirectory() throws IOException {
        Path outside = tmp.resolve("outside");
        Files.createDirectories(outside);
        Files.createSymbolicLink(folderRoot.resolve("link"), outside);

        List<IncomingChunk> chunks = List.of(chunk("x"));
        assertThrows(UnsafeRelativePathException.class, () -> assembler.apply(
                folderRoot, tempDir, "link/escaped.txt", chunks, fileHash("x"), PreviousFileState.none()));
    }

    @Test
    void rejectsChunkWhoseBytesDoNotMatchItsClaimedHash() {
        IncomingChunk tampered = new IncomingChunk(hex("expected".getBytes(StandardCharsets.UTF_8)),
                "actually different".getBytes(StandardCharsets.UTF_8));
        assertThrows(ChunkHashMismatchException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", List.of(tampered), fileHash("expected"), PreviousFileState.none()));
    }

    @Test
    void rejectsAssembledFileThatDoesNotMatchExpectedFileHash() {
        List<IncomingChunk> chunks = List.of(chunk("a"), chunk("b"));
        // Correct per-chunk hashes, but chunks given in the wrong order vs. the expected file hash.
        byte[] wrongOrderHash = fileHash("b", "a");
        assertThrows(AssembledFileHashMismatchException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", chunks, wrongOrderHash, PreviousFileState.none()));
    }

    @Test
    void stagedChunksSurviveAFailedAssemblyForReuse() throws IOException {
        List<IncomingChunk> chunks = List.of(chunk("a"), chunk("b"));
        byte[] wrongHash = fileHash("a", "z");
        assertThrows(AssembledFileHashMismatchException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", chunks, wrongHash, PreviousFileState.none()));

        assertTrue(Files.exists(tempDir.resolve("chunk-" + chunk("a").hexId())));
        assertTrue(Files.exists(tempDir.resolve("chunk-" + chunk("b").hexId())));

        // A retry with the correct hash reuses the already-staged, already-verified chunks.
        assembler.apply(folderRoot, tempDir, "f.txt", chunks, fileHash("a", "b"), PreviousFileState.none());
        assertEquals("ab", Files.readString(folderRoot.resolve("f.txt")));
    }

    @Test
    void doesNotLeaveAPartialFileOnTargetWhenAssemblyFails() {
        List<IncomingChunk> chunks = List.of(chunk("a"), chunk("b"));
        byte[] wrongHash = fileHash("z", "z");
        assertThrows(AssembledFileHashMismatchException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", chunks, wrongHash, PreviousFileState.none()));

        assertTrue(Files.notExists(folderRoot.resolve("f.txt")));
    }
}
