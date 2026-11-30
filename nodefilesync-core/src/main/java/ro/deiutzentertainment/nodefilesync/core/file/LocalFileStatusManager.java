package ro.deiutzentertainment.nodefilesync.core.file;

import com.google.protobuf.ByteString;
import ro.deiutzentertainment.nodefilesync.core.datastorage.ApplicationDataHelper;
import ro.deiutzentertainment.nodefilesync.proto.TLastSynced;
import ro.deiutzentertainment.nodefilesync.proto.TSyncedFile;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * NFILESYNC-5 (Local state store): per-folder record of what this device last synced
 * ({@code folders/<id>/last_synced.pb}: path, size, mtime, hash -- v1 design, section 3).
 *
 * <p>Reworked from the previous version, which had two bugs: the in-memory map was keyed by the
 * whole {@code TMetadata} object (so, after a reload, two logically-equal-but-distinct instances
 * never merged into one entry) and {@code updateStatus} built a new {@code TLocalStatus} but never
 * actually put it back into the map it read it from in some cases, so edits were silently lost.
 * It is now keyed by folder id, and within a folder by path, matching the design doc's
 * {@code last_synced.pb} layout; every mutation stores the result back in the per-folder map.
 */
public class LocalFileStatusManager {

    private static volatile LocalFileStatusManager instance;

    public static LocalFileStatusManager getInstance() {
        if (instance == null) {
            synchronized (LocalFileStatusManager.class) {
                if (instance == null) {
                    instance = new LocalFileStatusManager(ApplicationDataHelper.getInstance());
                }
            }
        }
        return instance;
    }

    /** Test-only escape hatch so tests can rebuild the singleton against a fresh state dir. */
    public static void setInstanceForTesting(LocalFileStatusManager manager) {
        instance = manager;
    }

    private final ApplicationDataHelper applicationDataHelper;

    /** folderId -> (path -> last-synced record). Loaded lazily, one folder at a time. */
    private final Map<String, Map<String, TSyncedFile>> byFolder = new ConcurrentHashMap<>();

    public LocalFileStatusManager(ApplicationDataHelper applicationDataHelper) {
        this.applicationDataHelper = applicationDataHelper;
    }

    private Map<String, TSyncedFile> folderMap(String folderId) {
        return byFolder.computeIfAbsent(folderId, id -> {
            Map<String, TSyncedFile> map = new ConcurrentHashMap<>();
            TLastSynced loaded = applicationDataHelper.getLastSynced(id);
            for (TSyncedFile file : loaded.getFilesList()) {
                map.put(file.getPath(), file);
            }
            return map;
        });
    }

    /** Records (or replaces) what this device last synced for {@code path} within {@code folderId}. */
    public void updateFile(String folderId, String path, long size, long mtimeMillis, byte[] hash) {
        TSyncedFile record = TSyncedFile.newBuilder()
                .setPath(path)
                .setSize(size)
                .setMtimeMillis(mtimeMillis)
                .setHash(ByteString.copyFrom(hash))
                .build();
        folderMap(folderId).put(path, record);
    }

    public Optional<TSyncedFile> getFile(String folderId, String path) {
        return Optional.ofNullable(folderMap(folderId).get(path));
    }

    public void removeFile(String folderId, String path) {
        folderMap(folderId).remove(path);
    }

    /** All last-synced records known for {@code folderId}. */
    public Collection<TSyncedFile> getAll(String folderId) {
        return Collections.unmodifiableCollection(List.copyOf(folderMap(folderId).values()));
    }

    /** Persists {@code folderId}'s current in-memory state to its {@code last_synced.pb}. */
    public void save(String folderId) {
        Map<String, TSyncedFile> map = folderMap(folderId);
        TLastSynced snapshot = TLastSynced.newBuilder()
                .setFolderId(folderId)
                .addAllFiles(map.values())
                .build();
        applicationDataHelper.updateLastSynced(folderId, snapshot);
    }
}
