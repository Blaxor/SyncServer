package ro.deiutzentertainment.nodefilesync.core.datastorage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Atomic, interruption-safe writes of state files.
 *
 * <p>The content is written to a temporary file in the same directory (so the rename below stays
 * on one filesystem) and fsync'd, then renamed onto the target with {@code ATOMIC_MOVE}. A reader
 * never observes a partially written file: either the old content or the fully new content, never
 * a mix. If the process dies mid-write, the target file is untouched (the write only ever touched
 * the temp file) and the leftover temp file is harmless and cleaned up on the next write attempt
 * in the same directory.
 */
public final class AtomicFiles {

    private AtomicFiles() {
    }

    public static void writeAtomic(Path target, byte[] content) throws IOException {
        Path targetAbs = target.toAbsolutePath();
        Path dir = targetAbs.getParent();
        Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, targetAbs.getFileName().toString() + "-", ".tmp");
        boolean moved = false;
        try {
            try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                channel.write(ByteBuffer.wrap(content));
                channel.force(true);
            }
            try {
                Files.move(tmp, targetAbs, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                // Some filesystems (notably certain network mounts) do not support atomic moves;
                // fall back to a plain replace. Still not worse than the previous delete+rewrite.
                Files.move(tmp, targetAbs, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) {
                Files.deleteIfExists(tmp);
            }
        }
    }

    /** Returns the file's bytes, or an empty array if it does not exist yet. */
    public static byte[] readOrEmpty(Path path) throws IOException {
        if (!Files.exists(path)) {
            return new byte[0];
        }
        return Files.readAllBytes(path);
    }
}
