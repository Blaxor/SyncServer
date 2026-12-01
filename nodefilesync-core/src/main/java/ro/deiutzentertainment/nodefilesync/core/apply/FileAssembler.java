package ro.deiutzentertainment.nodefilesync.core.apply;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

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

    private static final int OPEN_FILE_MAX_ATTEMPTS = 5;
    private static final long OPEN_FILE_RETRY_DELAY_MILLIS = 100;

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
                       byte[] expectedFileHash, PreviousFileState previousState) throws IOException {
        Path target = resolveSafely(folderRoot, relativePath);

        try {
            Files.createDirectories(tempDir);
            Path assembled = stageAndAssemble(tempDir, relativePath, chunks, expectedFileHash);
            checkNotChangedSinceScan(target, relativePath, previousState);
            replaceAtomically(target, assembled, relativePath);
        } catch (IOException e) {
            if (isOutOfSpace(e)) {
                throw new InsufficientDiskSpaceException(e);
            }
            throw e;
        }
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
        Path assembled = Files.createTempFile(tempDir, "assemble-", ".tmp");
        MessageDigest fileDigest = newSha256();
        try (FileChannel out = FileChannel.open(assembled, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            for (IncomingChunk chunk : chunks) {
                Path staged = stageChunk(tempDir, chunk);
                byte[] bytes = Files.readAllBytes(staged);
                fileDigest.update(bytes);
                out.write(ByteBuffer.wrap(bytes));
            }
            out.force(true);
        }
        byte[] actualFileHash = fileDigest.digest();
        if (!java.util.Arrays.equals(actualFileHash, expectedFileHash)) {
            Files.deleteIfExists(assembled);
            throw new AssembledFileHashMismatchException(relativePath);
        }
        return assembled;
    }

    /** Writes (or reuses, if already staged from a previous crashed attempt) one chunk's bytes
     * as its own file named by hex id, verified against that id before being trusted. */
    private Path stageChunk(Path tempDir, IncomingChunk chunk) throws IOException {
        Path staged = tempDir.resolve("chunk-" + chunk.hexId());
        if (Files.exists(staged) && hexSha256(Files.readAllBytes(staged)).equals(chunk.hexId())) {
            return staged;
        }
        String actualHexId = hexSha256(chunk.bytes());
        if (!actualHexId.equals(chunk.hexId())) {
            throw new ChunkHashMismatchException(chunk.hexId());
        }
        Path tmp = Files.createTempFile(tempDir, "chunk-" + chunk.hexId() + "-", ".part");
        try (FileChannel out = FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            out.write(ByteBuffer.wrap(chunk.bytes()));
            out.force(true);
        }
        Files.move(tmp, staged, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        return staged;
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
        int attempts = 0;
        while (true) {
            attempts++;
            try {
                Files.move(assembled, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (FileSystemException e) {
                if (attempts >= OPEN_FILE_MAX_ATTEMPTS) {
                    throw new FileStillOpenException(relativePath, attempts);
                }
                sleep(OPEN_FILE_RETRY_DELAY_MILLIS);
            }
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
        return message != null && message.toLowerCase(java.util.Locale.ROOT).contains("space");
    }

    private static String hexSha256(byte[] bytes) {
        byte[] hash = newSha256().digest(bytes);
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
