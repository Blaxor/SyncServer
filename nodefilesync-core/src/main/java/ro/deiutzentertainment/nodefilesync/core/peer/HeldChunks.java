package ro.deiutzentertainment.nodefilesync.core.peer;

import ro.deiutzentertainment.nodefilesync.core.chunk.Chunk;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Supplier;

/**
 * The chunks of one folder this device can give to other devices: those inside the folder's files and those
 * already downloaded for a file that is not complete yet. Every chunk is hashed again before it is given away.
 * The sync adds chunks while other threads read them.
 */
public final class HeldChunks {

    /** A file as it was when its chunks were hashed. */
    public record HeldFile(Path path, long size, long modifiedMillis, List<TFileChunkMetadata> chunks) {
    }

    private record Location(HeldFile file, long offset, int length) {
    }

    private final Runnable rescan;
    /** Reading holds the read lock; releasing downloaded chunks takes the write lock, so it waits for the readers. */
    private final ReadWriteLock inUse = new ReentrantReadWriteLock();
    private final Map<String, Path> staged = new ConcurrentHashMap<>();
    private volatile Map<String, Location> inFiles = new ConcurrentHashMap<>();

    /** @param rescan called when a file is found changed, so that the folder is looked at again */
    public HeldChunks(Runnable rescan) {
        this.rescan = rescan;
    }

    /** Takes the files a scan found in place of the ones known so far. Downloaded chunks stay. */
    public void replaceFiles(Collection<HeldFile> files) {
        Map<String, Location> found = new ConcurrentHashMap<>();
        files.forEach(file -> addTo(found, file));
        inFiles = found;
    }

    /** Adds a file that was written after the last scan. */
    public void addFile(HeldFile file) {
        addTo(inFiles, file);
    }

    private static void addTo(Map<String, Location> chunks, HeldFile file) {
        long offset = 0;
        for (TFileChunkMetadata chunk : file.chunks()) {
            int length = Math.toIntExact(chunk.getLength());
            chunks.put(chunk.getId(), new Location(file, offset, length));
            offset += length;
        }
    }

    /** Adds a downloaded chunk that has a file of its own. */
    public void addStaged(String id, Path chunkFile) {
        staged.put(id, chunkFile);
    }

    /** Stops giving away the downloaded chunks in this folder. On return nobody reads them, so they may be deleted. */
    public void releaseStaged(Path dir) {
        inUse.writeLock().lock();
        try {
            staged.values().removeIf(chunk -> chunk.startsWith(dir));
        } finally {
            inUse.writeLock().unlock();
        }
    }

    /** Which of these chunks can be asked for. */
    public Set<String> held(Collection<String> ids) {
        Map<String, Location> files = inFiles;
        Set<String> held = new HashSet<>();
        for (String id : ids) {
            if (staged.containsKey(id) || files.containsKey(id)) {
                held.add(id);
            }
        }
        return held;
    }

    /** The bytes of a chunk, or empty when it is not held or no longer has the content it should have. */
    public Optional<byte[]> read(String id) {
        return whileReading(() -> readStaged(id).or(() -> readFromFile(id)));
    }

    /** Runs the action while no downloaded chunk can be released. */
    <T> T whileReading(Supplier<T> action) {
        inUse.readLock().lock();
        try {
            return action.get();
        } finally {
            inUse.readLock().unlock();
        }
    }

    private Optional<byte[]> readStaged(String id) {
        Path chunk = staged.get(id);
        if (chunk == null) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Files.readAllBytes(chunk);
            if (Chunk.idOf(bytes).equals(id)) {
                return Optional.of(bytes);
            }
        } catch (IOException e) {
            // Unreadable is treated like damaged: the chunk is withdrawn below.
        }
        staged.remove(id, chunk);
        return Optional.empty();
    }

    private Optional<byte[]> readFromFile(String id) {
        Location at = inFiles.get(id);
        if (at == null) {
            return Optional.empty();
        }
        try {
            if (unchanged(at.file())) {
                byte[] bytes = readRange(at);
                if (Chunk.idOf(bytes).equals(id)) {
                    return Optional.of(bytes);
                }
            }
        } catch (IOException e) {
            // Unreadable is treated like changed: the file is withdrawn below.
        }
        withdraw(at.file());
        return Optional.empty();
    }

    private static boolean unchanged(HeldFile file) throws IOException {
        return Files.size(file.path()) == file.size()
                && Files.getLastModifiedTime(file.path()).toMillis() == file.modifiedMillis();
    }

    /** Reads the chunk's bytes; a file that became shorter gives fewer, which the hash then shows. */
    private static byte[] readRange(Location at) throws IOException {
        ByteBuffer bytes = ByteBuffer.allocate(at.length());
        try (FileChannel in = FileChannel.open(at.file().path())) {
            while (bytes.hasRemaining() && in.read(bytes, at.offset() + bytes.position()) >= 0) {
                // reads until the chunk is complete or the file ends
            }
        }
        return bytes.array();
    }

    /** Stops giving away any chunk of a changed file and asks for one scan of the folder. */
    private void withdraw(HeldFile file) {
        if (inFiles.values().removeIf(at -> at.file() == file)) {
            rescan.run();
        }
    }
}
