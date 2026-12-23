package ro.deiutzentertainment.nodefilesync.cli.sync;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderPathConflictException;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Joins a folder the server shares: the local folder must be missing or empty, hidden files included,
 * and it is filled by a normal sync that leaves out the given excludes. Joining again with the same id and path resumes the first download.
 */
public final class FolderJoin {

    private final FolderSync sync;
    private final FolderRegistry registry;
    private final FolderSync.DiskSpace disk;

    public FolderJoin(FolderSync sync, FolderRegistry registry) {
        this(sync, registry, p -> Files.getFileStore(p).getUsableSpace());
    }

    FolderJoin(FolderSync sync, FolderRegistry registry, FolderSync.DiskSpace disk) {
        this.sync = sync;
        this.registry = registry;
        this.disk = disk;
    }

    public FolderSync.Outcome join(String folderId, String name, Path target, List<String> excludes,
                                   FolderSync.Progress progress)
            throws FolderSync.SyncException, IOException {
        Path path = target.toAbsolutePath().normalize();
        Optional<FolderRecord> known = registry.findById(folderId);
        if (known.isPresent()) {
            if (!known.get().localPath().toAbsolutePath().normalize().equals(path)) {
                throw new FolderSync.SyncException(ErrorCode.FOLDER_ALREADY_REGISTERED,
                        "this device already syncs that folder at " + known.get().localPath());
            }
            return sync.sync(known.get(), progress);
        }
        checkEmpty(folderId, path);
        TMetadata manifest = sync.manifest(folderId).getManifest();
        long need = 0;
        for (TFileMetadata f : manifest.getFilesList()) {
            if (f.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE) {
                need += f.getSize();
            }
        }
        Path existing = path;
        while (!Files.exists(existing)) {
            existing = existing.getParent();
        }
        if (disk.usableBytes(existing) < need) {
            throw new FolderSync.SyncException(ErrorCode.DEVICE_DISK_FULL, "not enough free space: the folder needs "
                    + SyncRunner.size(need) + "; free space, then join again");
        }
        FolderRecord folder;
        try {
            folder = registry.add(new FolderRecord(folderId, name, path, excludes, true,
                    FolderRecord.DEFAULT_SEND_DELAY));
        } catch (FolderPathConflictException e) {
            throw new FolderSync.SyncException(e.code(), e.getMessage());
        } catch (UncheckedIOException e) {
            throw new FolderSync.SyncException(ErrorCode.of(e, ErrorCode.LOCAL_FOLDER_NOT_WRITABLE),
                    e.getMessage() + ": " + e.getCause().getMessage());
        }
        return sync.sync(folder, progress);
    }

    /** Refuses a folder that holds anything but this folder's own marker. */
    private static void checkEmpty(String folderId, Path path) throws FolderSync.SyncException, IOException {
        if (!Files.exists(path)) {
            return;
        }
        if (!Files.isDirectory(path)) {
            throw new FolderSync.SyncException(ErrorCode.TARGET_NOT_FOLDER, path + " is not a folder");
        }
        try (Stream<Path> entries = Files.list(path)) {
            for (Path p : entries.toList()) {
                boolean ownMarker = p.getFileName().toString().equals(FolderMarkerFile.FILE_NAME)
                        && FolderMarkerFile.read(path).map(folderId::equals).orElse(false);
                if (!ownMarker) {
                    throw new FolderSync.SyncException(ErrorCode.TARGET_NOT_EMPTY,
                            path + " is not empty; join into an empty or new folder"
                            + " (only the device that created the folder may start with files)");
                }
            }
        }
    }
}
