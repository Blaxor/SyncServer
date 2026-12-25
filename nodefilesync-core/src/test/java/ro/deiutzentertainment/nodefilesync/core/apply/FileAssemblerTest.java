package ro.deiutzentertainment.nodefilesync.core.apply;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Map;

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
    void aStagedChunkIsNotAskedForAgain() throws IOException {
        IncomingChunk staged = chunk("hello ");
        assembler.stage(tempDir, staged.hexId(), "hello ".getBytes(StandardCharsets.UTF_8));
        IncomingChunk notToBeOpened = new IncomingChunk(staged.hexId(), () -> {
            throw new IOException("the staged chunk was asked for again");
        });

        assembler.apply(folderRoot, tempDir, "a.txt", List.of(notToBeOpened, chunk("world")),
                fileHash("hello ", "world"), PreviousFileState.none());

        assertEquals("hello world", Files.readString(folderRoot.resolve("a.txt")));
    }

    @Test
    void aDamagedStagedChunkIsNoLongerListedWhenItsSourceFails() throws IOException {
        IncomingChunk chunk = chunk("hello");
        Path staged = assembler.stage(tempDir, chunk.hexId(), "hello".getBytes(StandardCharsets.UTF_8));
        Files.writeString(staged, "");
        IncomingChunk notAvailable = new IncomingChunk(chunk.hexId(), () -> {
            throw new IOException("the chunk is not available");
        });

        assertThrows(IOException.class, () -> assembler.apply(folderRoot, tempDir, "a.txt", List.of(notAvailable),
                fileHash("hello"), PreviousFileState.none()));

        assertEquals(Map.of(), FileAssembler.stagedChunks(tempDir));
    }

    @Test
    void stagedChunksListsOnlyFinishedChunks() throws IOException {
        IncomingChunk chunk = chunk("hello");
        Path staged = assembler.stage(tempDir, chunk.hexId(), "hello".getBytes(StandardCharsets.UTF_8));
        Files.writeString(staged.resolveSibling(staged.getFileName() + ".part"), "hel");

        assertEquals(Map.of(chunk.hexId(), staged), FileAssembler.stagedChunks(tempDir));
        assertEquals(Map.of(), FileAssembler.stagedChunks(tmp.resolve("missing")));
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
    void readsChunksOneAtATimeAndClosesEachAfterUse() throws IOException {
        java.util.concurrent.atomic.AtomicInteger open = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.atomic.AtomicInteger maxOpen = new java.util.concurrent.atomic.AtomicInteger();
        List<IncomingChunk> chunks = new java.util.ArrayList<>();
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            String part = "part-" + i + ";";
            all.append(part);
            byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
            chunks.add(new IncomingChunk(hex(bytes), () -> {
                maxOpen.accumulateAndGet(open.incrementAndGet(), Math::max);
                return new java.io.FilterInputStream(new java.io.ByteArrayInputStream(bytes)) {
                    private boolean closed;

                    @Override
                    public void close() throws IOException {
                        if (!closed) {
                            closed = true;
                            open.decrementAndGet();
                        }
                        super.close();
                    }
                };
            }));
        }

        assembler.apply(folderRoot, tempDir, "f.txt", chunks, fileHash(all.toString()), PreviousFileState.none());

        assertEquals(all.toString(), Files.readString(folderRoot.resolve("f.txt")));
        assertEquals(1, maxOpen.get());
        assertEquals(0, open.get());
    }

    @Test
    void assemblesWithoutAFileHashWhenTheCallerCheckedTheChunkList() throws IOException {
        assembler.apply(folderRoot, tempDir, "f.txt", List.of(chunk("a"), chunk("b")), PreviousFileState.none());

        assertEquals("ab", Files.readString(folderRoot.resolve("f.txt")));
    }

    @Test
    void stillChecksEachChunkWithoutAFileHash() {
        IncomingChunk tampered = new IncomingChunk(hex("expected".getBytes(StandardCharsets.UTF_8)),
                "actually different".getBytes(StandardCharsets.UTF_8));
        assertThrows(ChunkHashMismatchException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", List.of(tampered), PreviousFileState.none()));
        assertTrue(Files.notExists(folderRoot.resolve("f.txt")));
    }

    @Test
    void leavesOnlyTheChunksWhenTheTargetCannotBeReplaced() throws IOException {
        Files.writeString(folderRoot.resolve("f.txt"), "old");
        PreviousFileState wrongState = new PreviousFileState(true, 99, 0);

        assertThrows(TargetChangedSinceScanException.class, () -> assembler.apply(
                folderRoot, tempDir, "f.txt", List.of(chunk("a")), wrongState));

        try (var files = Files.list(tempDir)) {
            assertEquals(List.of("chunk-" + chunk("a").hexId()),
                    files.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test
    void aFileErrorInAFolderNamedWorkspaceIsNotAFullDisk() {
        IncomingChunk denied = new IncomingChunk(chunk("hello").hexId(), () -> {
            throw new AccessDeniedException("/home/me/workspace/a.txt");
        });

        assertThrows(AccessDeniedException.class, () -> assembler.apply(folderRoot, tempDir, "a.txt", List.of(denied),
                fileHash("hello"), PreviousFileState.none()));
    }

    @Test
    void aFileErrorWhoseReasonIsNoSpaceIsAFullDisk() {
        IncomingChunk noRoom = new IncomingChunk(chunk("hello").hexId(), () -> {
            throw new FileSystemException("/home/me/a.txt", null, "No space left on device");
        });

        assertThrows(InsufficientDiskSpaceException.class, () -> assembler.apply(folderRoot, tempDir, "a.txt",
                List.of(noRoom), fileHash("hello"), PreviousFileState.none()));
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
