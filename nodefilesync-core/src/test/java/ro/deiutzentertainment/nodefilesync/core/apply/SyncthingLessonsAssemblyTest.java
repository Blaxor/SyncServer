package ro.deiutzentertainment.nodefilesync.core.apply;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.chunk.Chunk;
import ro.deiutzentertainment.nodefilesync.core.chunk.FastCdcChunker;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsAssemblyTest {

    private final FileAssembler assembler = new FileAssembler();
    @TempDir
    Path tmp;
    private Path root;
    private Path work;

    @BeforeEach
    void setUp() throws IOException {
        root = Files.createDirectories(tmp.resolve("share"));
        work = tmp.resolve("work");
    }

    private static byte[] sha(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String hex(byte[] hash) {
        StringBuilder sb = new StringBuilder();
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static IncomingChunk chunk(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return new IncomingChunk(hex(sha(bytes)), bytes);
    }

    private static byte[] hashOf(String content) {
        return sha(content.getBytes(StandardCharsets.UTF_8));
    }

    private long leftoverTempFiles() throws IOException {
        if (!Files.exists(work)) {
            return 0;
        }
        try (Stream<Path> s = Files.list(work)) {
            return s.filter(p -> p.getFileName().toString().startsWith("assemble-")).count();
        }
    }

    @Test
    void renameOntoNonEmptyDirectoryFailsAndKeepsItsFiles() throws IOException {
        Path dir = Files.createDirectories(root.resolve("taken"));
        Files.writeString(dir.resolve("inner.txt"), "keep");
        PreviousFileState seen = new PreviousFileState(true, Files.size(dir), Files.getLastModifiedTime(dir).toMillis());

        assertThrows(RuntimeException.class, () -> assembler.apply(root, work, "taken", List.of(chunk("data")),
                hashOf("data"), seen));

        assertTrue(Files.isDirectory(dir));
        assertEquals("keep", Files.readString(dir.resolve("inner.txt")));
    }

    @Test
    void failedRenameKeepsTheVerifiedAssembledFileOnDisk() throws IOException {
        Path dir = Files.createDirectories(root.resolve("taken"));
        Files.writeString(dir.resolve("inner.txt"), "keep");
        PreviousFileState seen = new PreviousFileState(true, Files.size(dir), Files.getLastModifiedTime(dir).toMillis());

        assertThrows(RuntimeException.class, () -> assembler.apply(root, work, "taken", List.of(chunk("good bytes")),
                hashOf("good bytes"), seen));

        List<byte[]> kept = new ArrayList<>();
        try (Stream<Path> s = Files.list(work)) {
            for (Path p : s.filter(p -> p.getFileName().toString().startsWith("assemble-")).toList()) {
                kept.add(Files.readAllBytes(p));
            }
        }
        assertEquals(1, kept.size());
        assertArrayEquals("good bytes".getBytes(StandardCharsets.UTF_8), kept.get(0));
    }

    @Disabled("Bug: when the final rename keeps failing, the error says the file is held open and drops the underlying cause")
    @Test
    void renameFailureReportsTheUnderlyingCause() throws IOException {
        Path dir = Files.createDirectories(root.resolve("taken"));
        Files.writeString(dir.resolve("inner.txt"), "keep");
        PreviousFileState seen = new PreviousFileState(true, Files.size(dir), Files.getLastModifiedTime(dir).toMillis());

        RuntimeException e = assertThrows(RuntimeException.class, () -> assembler.apply(root, work, "taken",
                List.of(chunk("data")), hashOf("data"), seen));

        assertTrue(e.getCause() != null, "the exception should carry the failure that stopped the rename");
    }

    @Test
    void emptyResultFailsTheHashCheckAndCreatesNoFile() throws IOException {
        assertThrows(AssembledFileHashMismatchException.class, () -> assembler.apply(root, work, "empty.bin", List.of(),
                hashOf("expected content"), PreviousFileState.none()));

        assertFalse(Files.exists(root.resolve("empty.bin")));
        assertEquals(0, leftoverTempFiles());
    }

    @Test
    void emptyFileWithNoChunksIsWrittenWhenItsHashMatches() throws IOException {
        assembler.apply(root, work, "empty.bin", List.of(), sha(new byte[0]), PreviousFileState.none());

        assertEquals(0, Files.size(root.resolve("empty.bin")));
        assertEquals(0, leftoverTempFiles());
    }

    @Test
    void hashMismatchKeepsTheExistingFileAndLeavesNoTemporaryFile() throws IOException {
        Path target = root.resolve("save.dat");
        Files.writeString(target, "good old content");
        PreviousFileState seen = new PreviousFileState(true, Files.size(target), Files.getLastModifiedTime(target).toMillis());

        assertThrows(AssembledFileHashMismatchException.class, () -> assembler.apply(root, work, "save.dat",
                List.of(chunk("partial")), hashOf("the whole file"), seen));

        assertEquals("good old content", Files.readString(target));
        assertEquals(0, leftoverTempFiles());
    }

    @Test
    void abortedChunkStreamLeavesNoFileAndNoAssembledTemporaryFile() throws IOException {
        byte[] first = "first part".getBytes(StandardCharsets.UTF_8);
        IncomingChunk ok = new IncomingChunk(hex(sha(first)), first);
        IncomingChunk dropped = new IncomingChunk(hex(sha(new byte[]{1})), () -> new ByteArrayInputStream(new byte[0]) {
            @Override
            public synchronized int read(byte[] b, int off, int len) {
                throw new IllegalStateException("connection dropped");
            }
        });

        assertThrows(RuntimeException.class, () -> assembler.apply(root, work, "big.bin", List.of(ok, dropped),
                null, PreviousFileState.none()));

        assertFalse(Files.exists(root.resolve("big.bin")));
        assertEquals(0, leftoverTempFiles());
    }

    @Test
    void corruptedChunkLeftInTheTempDirectoryIsReplacedAndDoesNotBlockTheRebuild() throws IOException {
        IncomingChunk c = chunk("real bytes");
        Files.createDirectories(work);
        Files.writeString(work.resolve("chunk-" + c.hexId()), "garbage from an earlier crash");
        Files.writeString(work.resolve("assemble-999.tmp"), "stale");

        assembler.apply(root, work, "f.txt", List.of(c), hashOf("real bytes"), PreviousFileState.none());

        assertEquals("real bytes", Files.readString(root.resolve("f.txt")));
    }

    @Test
    void existingFileIsReplacedWithTheNewContent() throws IOException {
        Path target = root.resolve("doc.txt");
        Files.writeString(target, "old edited elsewhere");
        PreviousFileState seen = new PreviousFileState(true, Files.size(target), Files.getLastModifiedTime(target).toMillis());

        assembler.apply(root, work, "doc.txt", List.of(chunk("new")), hashOf("new"), seen);

        assertEquals("new", Files.readString(target));
        assertEquals(0, leftoverTempFiles());
    }

    @Test
    void writeThroughSymlinkedParentPointingOutsideIsRefused() throws IOException {
        Path outside = Files.createDirectories(tmp.resolve("outside"));
        Files.createSymbolicLink(root.resolve("escape"), outside);

        assertThrows(UnsafeRelativePathException.class, () -> assembler.apply(root, work, "escape/pwned.txt",
                List.of(chunk("x")), hashOf("x"), PreviousFileState.none()));

        try (Stream<Path> s = Files.list(outside)) {
            assertEquals(0, s.count());
        }
    }

    @Test
    void namesDifferingOnlyByCaseAssembleToTheirOwnContent() throws IOException {
        assembler.apply(root, work, "Notes.txt", List.of(chunk("upper")), hashOf("upper"), PreviousFileState.none());
        assembler.apply(root, work, "notes.txt", List.of(chunk("lower")), hashOf("lower"), PreviousFileState.none());

        assertEquals("upper", Files.readString(root.resolve("Notes.txt")));
        assertEquals("lower", Files.readString(root.resolve("notes.txt")));
    }

    @Test
    void zeroFilledFileOfPowerOfTwoSizeRebuildsFromItsChunks() throws IOException {
        byte[] zeros = new byte[1 << 20];
        List<IncomingChunk> chunks = new ArrayList<>();
        int offset = 0;
        for (Chunk c : new FastCdcChunker(ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion.current())
                .chunk(new ByteArrayInputStream(zeros))) {
            int len = (int) c.length();
            byte[] part = java.util.Arrays.copyOfRange(zeros, offset, offset + len);
            offset += len;
            chunks.add(new IncomingChunk(c.hexId(), part));
        }

        assembler.apply(root, work, "zeros.bin", chunks, sha(zeros), PreviousFileState.none());

        assertArrayEquals(zeros, Files.readAllBytes(root.resolve("zeros.bin")));
    }

    @Disabled("Bug: assembled files are created through a temp file with owner-only mode, so umask and the replaced file's mode are ignored")
    @Test
    void newFileModeFollowsTheProcessUmask() throws IOException {
        Path reference = Files.createFile(root.resolve("reference.txt"));
        Set<PosixFilePermission> expected = Files.getPosixFilePermissions(reference);
        assertFalse(expected.equals(PosixFilePermissions.fromString("rw-------")) , "test needs a umask that allows group or other access");

        assembler.apply(root, work, "assembled.txt", List.of(chunk("x")), hashOf("x"), PreviousFileState.none());

        assertEquals(expected, Files.getPosixFilePermissions(root.resolve("assembled.txt")));
    }

    @Disabled("Bug: replacing an existing file drops its mode bits; the new file comes out owner-only")
    @Test
    void replacedFileKeepsItsPreviousMode() throws IOException {
        Path target = root.resolve("shared.txt");
        Files.writeString(target, "old");
        Files.setPosixFilePermissions(target, PosixFilePermissions.fromString("rw-rw-r--"));
        PreviousFileState seen = new PreviousFileState(true, Files.size(target), Files.getLastModifiedTime(target).toMillis());

        assembler.apply(root, work, "shared.txt", List.of(chunk("new")), hashOf("new"), seen);

        assertEquals(PosixFilePermissions.fromString("rw-rw-r--"), Files.getPosixFilePermissions(target));
    }
}
