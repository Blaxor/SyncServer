package ro.deiutzentertainment.nodefilesync.core.apply;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SyncthingLessonsNamesAssembleTest {

    private final FileAssembler assembler = new FileAssembler();
    @TempDir
    Path tmp;

    private static IncomingChunk chunk(String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        return new IncomingChunk(hex(bytes), bytes);
    }

    private static String hex(byte[] bytes) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<String> childNames(Path dir) throws IOException {
        List<String> names = new ArrayList<>();
        try (DirectoryStream<Path> s = Files.newDirectoryStream(dir)) {
            for (Path p : s) {
                names.add(p.getFileName().toString());
            }
        }
        return names;
    }

    private Path root() throws IOException {
        return Files.createDirectories(tmp.resolve("folder"));
    }

    @Test
    void emojiAndNonLatinPathIsWrittenWithTheExactName() throws IOException {
        Path root = root();
        String rel = "😀 dir/日本語 🚀.txt";
        assembler.apply(root, tmp.resolve("t"), rel, List.of(chunk("data")), PreviousFileState.none());

        assertEquals(List.of("😀 dir"), childNames(root));
        assertEquals(List.of("日本語 🚀.txt"), childNames(root.resolve("😀 dir")));
        assertEquals("data", Files.readString(root.resolve(rel)));
    }

    @Test
    void combiningMarkNameIsWrittenWithoutDroppingTheMark() throws IOException {
        Path root = root();
        String decomposed = "café.txt";
        assembler.apply(root, tmp.resolve("t"), decomposed, List.of(chunk("x")), PreviousFileState.none());

        List<String> names = childNames(root);
        assertEquals(1, names.size());
        assertEquals(decomposed, names.get(0));
    }

    @Test
    void nameLongerThanTheFilesystemLimitFailsAndLeavesNoTarget() throws IOException {
        Path root = root();
        String tooLong = "a".repeat(300) + ".txt";
        assertThrows(Exception.class,
                () -> assembler.apply(root, tmp.resolve("t"), "d/" + tooLong, List.of(chunk("x")), PreviousFileState.none()));

        assertTrue(childNames(root).stream().noneMatch(n -> n.contains(tooLong)));
        assertTrue(!Files.exists(root.resolve("d").resolve(tooLong)));
    }

    @Test
    void nameLongerThanTheFilesystemLimitIsNotReportedAsOpenFile() throws IOException {
        Path root = root();
        String tooLong = "a".repeat(300) + ".txt";
        Exception e = assertThrows(Exception.class,
                () -> assembler.apply(root, tmp.resolve("t"), tooLong, List.of(chunk("x")), PreviousFileState.none()));
        assertTrue(!(e instanceof FileStillOpenException), e.getMessage());
    }

    @Test
    void permissionDeniedOnTheFolderWaitsAfterOneAttemptInsteadOfRetrying() throws IOException {
        assumeFalse(System.getProperty("os.name").toLowerCase().startsWith("windows"));
        Path root = root();
        Path locked = Files.createDirectories(root.resolve("locked"));
        assumeTrue(locked.toFile().setWritable(false));
        try {
            assumeFalse(Files.isWritable(locked));
            FileStillOpenException e = assertThrows(FileStillOpenException.class,
                    () -> assembler.apply(root, tmp.resolve("t"), "locked/a.txt", List.of(chunk("x")), PreviousFileState.none()));
            assertTrue(e.getMessage().contains("after 1 attempts"), e.getMessage());
            assertTrue(e.getMessage().contains("permission denied"), e.getMessage());
            assertFalse(e.getMessage().contains("held open"), e.getMessage());
        } finally {
            locked.toFile().setWritable(true);
        }
    }

    @Test
    void aSharingViolationStillSaysTheFileIsHeldOpen() {
        FileStillOpenException e = new FileStillOpenException("a.txt", 5,
                new java.nio.file.FileSystemException("a.txt", null, "being used by another process"));
        assertTrue(e.getMessage().contains("still held open"), e.getMessage());
    }
}
