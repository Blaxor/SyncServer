package ro.deiutzentertainment.nodefilesync.core.datastorage;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Atomic, interruption-safe writes of state files.
 *
 * <p>The content is written to a temporary file in the same directory (so the rename below stays
 * on one filesystem) and fsync'd, then renamed onto the target with {@code ATOMIC_MOVE}. A reader
 * never observes a partially written file: either the old content or the fully new content, never
 * a mix. If the process dies mid-write, the target file is untouched (the write only ever touched
 * the temp file) and the leftover temp file is harmless. The first write of a target in this
 * process deletes leftover temp files of that target that are older than a minute; younger ones
 * may belong to a write that is still running.
 */
public final class AtomicFiles {

    /** A leftover temp file must be at least this old before it is deleted. */
    private static final Duration LEFTOVER_MIN_AGE = Duration.ofMinutes(1);

    /** Targets whose leftover temp files were already cleaned in this process. */
    private static final Set<Path> CLEANED_TARGETS = ConcurrentHashMap.newKeySet();

    private AtomicFiles() {
    }

    public static void writeAtomic(Path target, byte[] content) throws IOException {
        Path targetAbs = resolveLink(target.toAbsolutePath());
        Path dir = targetAbs.getParent();
        Files.createDirectories(dir);
        if (CLEANED_TARGETS.add(targetAbs)) {
            removeLeftoverTempFiles(dir, targetAbs.getFileName().toString());
        }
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

    /** Deletes temp files of this target that an interrupted earlier write left and that are old enough. */
    private static void removeLeftoverTempFiles(Path dir, String targetName) {
        Pattern leftover = Pattern.compile(Pattern.quote(targetName) + "-\\d+\\.tmp");
        long cutoff = System.currentTimeMillis() - LEFTOVER_MIN_AGE.toMillis();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir,
                p -> leftover.matcher(p.getFileName().toString()).matches())) {
            for (Path p : stream) {
                try {
                    if (Files.getLastModifiedTime(p).toMillis() <= cutoff) {
                        Files.deleteIfExists(p);
                    }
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
