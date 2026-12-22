package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.apply.InsufficientDiskSpaceException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Verified chunks a device has uploaded but the server has not yet written into real files.
 * They live in the reserved temporary folder on the files volume, one folder per share, and
 * survive restarts.
 */
public final class ChunkStore {

    private static final Pattern CHUNK_ID = Pattern.compile("[0-9a-f]{64}");
    private static final String PARTIAL_PREFIX = "incoming-";
    private static final String PARTIAL_SUFFIX = ".part";

    private final Path root;
    private final FreeSpace freeSpace;

    public ChunkStore(ServerFolderPathRules rules, FreeSpace freeSpace) {
        this.root = rules.temporaryDirectory().resolve("chunks");
        this.freeSpace = freeSpace;
    }

    /** True if the id is a lower-case hex SHA-256. */
    public static boolean isChunkId(String id) {
        return id != null && CHUNK_ID.matcher(id).matches();
    }

    /** Lower-case hex SHA-256 of the bytes. */
    public static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public boolean has(String folderId, String chunkId) {
        return isChunkId(chunkId) && Files.isRegularFile(path(folderId, chunkId));
    }

    /** The chunk's bytes, if held and still matching their id. */
    public Optional<byte[]> get(String folderId, String chunkId) {
        if (!has(folderId, chunkId)) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Files.readAllBytes(path(folderId, chunkId));
            return sha256Hex(bytes).equals(chunkId) ? Optional.of(bytes) : Optional.empty();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    /**
     * Stores the chunk after checking its bytes hash to its id.
     *
     * @return false if the bytes do not match the id; nothing is stored then
     * @throws InsufficientDiskSpaceException if the disk has no room for it
     */
    public boolean put(String folderId, String chunkId, byte[] bytes) {
        if (!isChunkId(chunkId) || !sha256Hex(bytes).equals(chunkId)) {
            return false;
        }
        Path target = path(folderId, chunkId);
        try {
            Files.createDirectories(target.getParent());
            if (freeSpace.usableBytes(target.getParent()) < bytes.length) {
                throw new InsufficientDiskSpaceException(new IOException("No space left on device"));
            }
            Path tmp = Files.createTempFile(target.getParent(), PARTIAL_PREFIX, PARTIAL_SUFFIX);
            try {
                Files.write(tmp, bytes);
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            return true;
        } catch (IOException e) {
            String message = e.getMessage();
            if (message != null && message.toLowerCase(java.util.Locale.ROOT).contains("space")) {
                throw new InsufficientDiskSpaceException(e);
            }
            throw new UncheckedIOException(e);
        }
    }

    public void remove(String folderId, String chunkId) {
        if (!isChunkId(chunkId)) {
            return;
        }
        try {
            Files.deleteIfExists(path(folderId, chunkId));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Removes the share's chunks that are not in {@code keep} and were stored at least
     * {@code minAge} ago, so chunks of an upload still in progress are left alone.
     */
    public void prune(String folderId, Set<String> keep, Duration minAge) {
        Path dir = root.resolve(folderId);
        if (!Files.isDirectory(dir)) {
            return;
        }
        long cutoff = System.currentTimeMillis() - minAge.toMillis();
        try (Stream<Path> files = Files.list(dir)) {
            for (Path f : files.toList()) {
                String name = f.getFileName().toString();
                boolean partialUpload = name.startsWith(PARTIAL_PREFIX) && name.endsWith(PARTIAL_SUFFIX);
                boolean unusedChunk = isChunkId(name) && !keep.contains(name);
                if ((partialUpload || unusedChunk) && Files.getLastModifiedTime(f).toMillis() <= cutoff) {
                    Files.deleteIfExists(f);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path path(String folderId, String chunkId) {
        return root.resolve(folderId).resolve(chunkId);
    }
}
