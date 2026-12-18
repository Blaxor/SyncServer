package ro.deiutzentertainment.nodefilesync.core.datastorage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.NoSuchFileException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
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

    /** Temp files of writes running in this process; cleanup of leftovers must not touch them. */
    private static final Set<Path> IN_PROGRESS = ConcurrentHashMap.newKeySet();

    private AtomicFiles() {
    }

    public static void writeAtomic(Path target, byte[] content) throws IOException {
        Path targetAbs = resolveLink(target.toAbsolutePath());
        Path dir = targetAbs.getParent();
        Files.createDirectories(dir);
        Path tmp;
        synchronized (IN_PROGRESS) {
            removeLeftoverTempFiles(dir, targetAbs.getFileName().toString());
            tmp = Files.createTempFile(dir, targetAbs.getFileName().toString() + "-", ".tmp");
            IN_PROGRESS.add(tmp);
        }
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
            IN_PROGRESS.remove(tmp);
            if (!moved) {
                Files.deleteIfExists(tmp);
            }
        }
    }

    /** Follows a symbolic link so the write updates the file it points to and the link stays. */
    private static Path resolveLink(Path path) throws IOException {
        if (!Files.isSymbolicLink(path)) {
            return path;
        }
        try {
            return path.toRealPath();
        } catch (NoSuchFileException e) {
            return path.getParent().resolve(Files.readSymbolicLink(path)).normalize();
        }
    }

    /** Deletes temp files that an interrupted earlier write of the same target left in the directory. */
    private static void removeLeftoverTempFiles(Path dir, String targetName) {
        Pattern leftover = Pattern.compile(Pattern.quote(targetName) + "-\\d+\\.tmp");
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir,
                p -> leftover.matcher(p.getFileName().toString()).matches() && !IN_PROGRESS.contains(p))) {
            for (Path p : stream) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // a leftover that cannot be removed does not stop the write
                }
            }
        } catch (IOException ignored) {
            // listing failed: skip the cleanup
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
