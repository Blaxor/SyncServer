package ro.deiutzentertainment.nodefilesync.core.manifest;

import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Remembers the entry a scan built for each file together with the size and the modification
 * time (to the precision the file system gives) it had. A later scan that finds the same size
 * and time reuses the entry instead of reading the file again. Safe for use by several scans.
 */
public final class HashMemory {

    private record Remembered(long size, FileTime modified, TFileMetadata entry) {
    }

    private final Map<Path, Remembered> remembered = new ConcurrentHashMap<>();

    /** The entry remembered for the file when its size and modification time are unchanged, else null. */
    TFileMetadata find(Path file, long size, FileTime modified) {
        Remembered r = remembered.get(file);
        return r != null && r.size() == size && r.modified().equals(modified) ? r.entry() : null;
    }

    /** Forgets the files under the root that the latest scan did not see, so the memory does not grow without limit. */
    void keepOnly(Path root, Set<Path> seen) {
        remembered.keySet().removeIf(file -> file.startsWith(root) && !seen.contains(file));
    }

    /** Number of files remembered. */
    int size() {
        return remembered.size();
    }

    void remember(Path file, long size, FileTime modified, TFileMetadata entry) {
        remembered.put(file, new Remembered(size, modified, entry));
    }
}
