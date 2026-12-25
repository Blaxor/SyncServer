package ro.deiutzentertainment.nodefilesync.core.apply;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Assembles a file from its chunks and safely applies it to a synced folder (design doc §5,
 * "file assembly and safe apply"). Each chunk is verified against its own hash and staged in a
 * temp directory outside any synced folder before anything touches the real file, so a crash
 * mid-apply never leaves a partially written target and never has to re-verify chunks it
 * already confirmed. The target is only replaced if it still matches the state it had when it
 * was scanned, and the replace itself is a single atomic rename.
 *
 * <p>Not thread-safe for the same (tempDir, relativePath) pair; callers serialize applies to the
 * same file.
 */
public final class FileAssembler {

    private static final boolean IS_WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    private static final int OPEN_FILE_MAX_ATTEMPTS = 5;
    private static final long OPEN_FILE_RETRY_DELAY_MILLIS = 100;
    private static final int COPY_BUFFER_BYTES = 64 * 1024;
    private static final String STAGED_PREFIX = "chunk-";
    private static final String UNFINISHED_SUFFIX = ".part";

    /**
     * @param folderRoot     the synced folder's root; {@code relativePath} must resolve inside it
     * @param tempDir        scratch directory outside any synced folder, for staged chunks and
     *                       the assembled file before its atomic rename into {@code folderRoot}
     * @param relativePath   the file's path within the folder, folder-separator {@code /}
     * @param chunks         the file's chunks, in file order
     * @param expectedFileHash the manifest's SHA-256 checksum for the whole file
     * @param previousState  the (size, mtime) the target had when it was scanned, or
     *                       {@link PreviousFileState#none()} if it was not expected to exist
     * @throws UnsafeRelativePathException       {@code relativePath} escapes {@code folderRoot}
     * @throws ChunkHashMismatchException        a chunk's bytes do not match its claimed hash
     * @throws AssembledFileHashMismatchException the concatenated file does not match {@code expectedFileHash}
     * @throws TargetChangedSinceScanException   the target no longer matches {@code previousState}
     * @throws FileStillOpenException            the target stayed open on every retry
     * @throws InsufficientDiskSpaceException    ran out of space; staged chunks are left in {@code tempDir}
     */
    public void apply(Path folderRoot, Path tempDir, String relativePath, List<IncomingChunk> chunks,
                       PreviousFileState previousState) throws IOException {
        apply(folderRoot, tempDir, relativePath, chunks, null, previousState);
    }

    /**
     * Same as the other {@code apply}, and also checks the assembled file against
     * {@code expectedFileHash} unless it is null. Pass null only when the caller has already
     * checked that the chunk list is the file's; each chunk is still checked against its id.
     */
    public void apply(Path folderRoot, Path tempDir, String relativePath, List<IncomingChunk> chunks,
                       byte[] expectedFileHash, PreviousFileState previousState) throws IOException {
        Path target = resolveSafely(folderRoot, relativePath);

        try {
            Files.createDirectories(tempDir);
            Path assembled = stageAndAssemble(tempDir, relativePath, chunks, expectedFileHash);
            try {
                checkNotChangedSinceScan(target, relativePath, previousState);
                replaceAtomically(target, assembled, relativePath);
            } finally {
                Files.deleteIfExists(assembled); // still there only when the target was not replaced
            }
        } catch (IOException e) {
            if (isOutOfSpace(e)) {
                throw new InsufficientDiskSpaceException(e);
            }
            throw e;
        }
    }

    /**
     * Stages a chunk ahead of {@code apply}, which then does not open the chunk's source. The caller has checked the
     * bytes against the id; {@code apply} checks them again. Different chunks may be staged at the same time.
     *
     * @return the staged chunk's file
     * @throws InsufficientDiskSpaceException ran out of space
     */
    public Path stage(Path tempDir, String hexId, byte[] bytes) throws IOException {
        try {
            Files.createDirectories(tempDir);
            Path staged = tempDir.resolve(STAGED_PREFIX + hexId);
            Path tmp = Files.createTempFile(tempDir, STAGED_PREFIX + hexId + "-", UNFINISHED_SUFFIX);
            try {
                Files.write(tmp, bytes);
                Files.move(tmp, staged, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
            return staged;
        } catch (IOException e) {
            if (isOutOfSpace(e)) {
                throw new InsufficientDiskSpaceException(e);
            }
            throw e;
        }
    }

    /** The files of the chunks staged in this folder, by hex id. */
    public static Map<String, Path> stagedChunks(Path tempDir) throws IOException {
        Map<String, Path> staged = new HashMap<>();
        if (Files.isDirectory(tempDir)) {
            try (Stream<Path> files = Files.list(tempDir)) {
                files.forEach(file -> {
                    String name = file.getFileName().toString();
                    if (name.startsWith(STAGED_PREFIX) && !name.endsWith(UNFINISHED_SUFFIX)) {
                        staged.put(name.substring(STAGED_PREFIX.length()), file);
                    }
                });
            }
        }
        return staged;
    }

    private Path resolveSafely(Path folderRoot, String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new UnsafeRelativePathException(relativePath);
        }
        Path rootAbs = folderRoot.toAbsolutePath().normalize();
        Path resolved = rootAbs.resolve(relativePath).normalize();
        if (!resolved.startsWith(rootAbs) || resolved.equals(rootAbs)) {
            throw new UnsafeRelativePathException(relativePath);
        }
        // Reject if any already-existing parent directory escapes the root through a symlink
        // (the component itself may not exist yet; its parents must).
        Path probe = resolved.getParent();
        while (probe != null && !probe.equals(rootAbs)) {
            if (Files.exists(probe, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Path real = probe.toRealPath();
                    if (!real.startsWith(rootAbs.toRealPath())) {
                        throw new UnsafeRelativePathException(relativePath);
                    }
                } catch (IOException e) {
                    throw new UnsafeRelativePathException(relativePath);
                }
            }
            probe = probe.getParent();
        }
        return resolved;
    }

    private Path stageAndAssemble(Path tempDir, String relativePath, List<IncomingChunk> chunks,
                                   byte[] expectedFileHash) throws IOException {
        Path assembled = tempDir.resolve("assemble-" + UUID.randomUUID() + ".tmp");
        MessageDigest fileDigest = newSha256();
        try (FileChannel out = FileChannel.open(assembled, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            for (IncomingChunk chunk : chunks) {
                Path staged = stageChunk(tempDir, chunk);
                try (InputStream in = Files.newInputStream(staged)) {
                    copy(in, out, fileDigest);
                }
            }
            out.force(true);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(assembled);
            throw e;
        }
        byte[] actualFileHash = fileDigest.digest();
        if (expectedFileHash != null && !java.util.Arrays.equals(actualFileHash, expectedFileHash)) {
            Files.deleteIfExists(assembled);
            throw new AssembledFileHashMismatchException(relativePath);
        }
        return assembled;
    }

    /** Writes (or reuses, if already staged from a previous crashed attempt) one chunk's bytes
     * as its own file named by hex id, verified against that id before being trusted. The bytes
     * are copied as a stream, so only a small buffer is held in memory. */
    private Path stageChunk(Path tempDir, IncomingChunk chunk) throws IOException {
        Path staged = tempDir.resolve(STAGED_PREFIX + chunk.hexId());
        if (Files.exists(staged)) {
            if (hexSha256(staged).equals(chunk.hexId())) {
                return staged;
            }
            Files.delete(staged); // damaged; must not count as staged when the source fails below
        }
        Path tmp = Files.createTempFile(tempDir, STAGED_PREFIX + chunk.hexId() + "-", UNFINISHED_SUFFIX);
        try {
            MessageDigest digest = newSha256();
            try (InputStream in = chunk.source().open();
                 FileChannel out = FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                copy(in, out, digest);
                out.force(true);
            }
            if (!hex(digest.digest()).equals(chunk.hexId())) {
                throw new ChunkHashMismatchException(chunk.hexId());
            }
            Files.move(tmp, staged, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return staged;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Copies the stream to the channel and feeds every byte to the digest. */
    private static void copy(InputStream in, FileChannel out, MessageDigest digest) throws IOException {
        byte[] buffer = new byte[COPY_BUFFER_BYTES];
        int n;
        while ((n = in.read(buffer)) > 0) {
            digest.update(buffer, 0, n);
            ByteBuffer slice = ByteBuffer.wrap(buffer, 0, n);
            while (slice.hasRemaining()) {
                out.write(slice);
            }
        }
    }

    private void checkNotChangedSinceScan(Path target, String relativePath, PreviousFileState previousState) throws IOException {
        boolean exists = Files.exists(target, LinkOption.NOFOLLOW_LINKS);
        if (!previousState.existed()) {
            if (exists) {
                throw new TargetChangedSinceScanException(relativePath);
            }
            return;
        }
        if (!exists) {
            throw new TargetChangedSinceScanException(relativePath);
        }
        long size = Files.size(target);
        long mtime = Files.getLastModifiedTime(target).toMillis();
        if (size != previousState.size() || mtime != previousState.modifiedTimeMillis()) {
            throw new TargetChangedSinceScanException(relativePath);
        }
    }

    private void replaceAtomically(Path target, Path assembled, String relativePath) throws IOException {
        Files.createDirectories(target.getParent());
        copyModeFromExisting(target, assembled);
        int attempts = 0;
        while (true) {
            attempts++;
            try {
                Files.move(assembled, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (FileSystemException e) {
                if (isOutOfSpace(e)) {
                    throw e;
                }
                if (!isHeldOpen(e)) {
                    throw new UncheckedIOException("Could not move the assembled file onto " + relativePath, e);
                }
                if (attempts >= OPEN_FILE_MAX_ATTEMPTS || !mayPassOnRetry(e)) {
                    throw new FileStillOpenException(relativePath, attempts, e);
                }
                sleep(OPEN_FILE_RETRY_DELAY_MILLIS);
            }
        }
    }

    /**
     * Windows reports a file held by another process as access denied, which can pass. Elsewhere
     * access denied is a permission problem that retrying within milliseconds does not fix.
     */
    private static boolean mayPassOnRetry(FileSystemException e) {
        return IS_WINDOWS || !(e instanceof AccessDeniedException);
    }

    /** True for failures that mean the file cannot be replaced now (locked, or not writable) and the replace should wait. */
    private static boolean isHeldOpen(FileSystemException e) {
        if (e instanceof AccessDeniedException) {
            return true;
        }
        String text = String.valueOf(e.getReason()).toLowerCase(Locale.ROOT);
        return text.contains("being used") || text.contains("busy") || text.contains("sharing violation");
    }

    /** Gives the assembled file the mode of the file it replaces, if there is one (the umask mode otherwise). */
    private static void copyModeFromExisting(Path target, Path assembled) throws IOException {
        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try {
            Set<PosixFilePermission> mode = Files.getPosixFilePermissions(target, LinkOption.NOFOLLOW_LINKS);
            Files.setPosixFilePermissions(assembled, mode);
        } catch (UnsupportedOperationException e) {
            // no POSIX modes on this filesystem
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static boolean isOutOfSpace(IOException e) {
        String message = e.getMessage();
        return message != null && message.toLowerCase(Locale.ROOT).contains("space");
    }

    private static String hexSha256(Path file) throws IOException {
        MessageDigest digest = newSha256();
        byte[] buffer = new byte[COPY_BUFFER_BYTES];
        try (InputStream in = Files.newInputStream(file)) {
            int n;
            while ((n = in.read(buffer)) > 0) {
                digest.update(buffer, 0, n);
            }
        }
        return hex(digest.digest());
    }

    private static String hex(byte[] hash) {
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
