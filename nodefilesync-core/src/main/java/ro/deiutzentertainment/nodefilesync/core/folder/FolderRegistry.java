package ro.deiutzentertainment.nodefilesync.core.folder;

import java.util.List;
import java.util.Optional;

/**
 * Registers and looks up a device's {@link FolderRecord}s.
 *
 * <p>This is a storage-agnostic interface on purpose: NFILESYNC-5 (running in parallel) owns the
 * real persistence mechanism (protobuf files, atomic writes, per-OS state dir locking). Whatever
 * backs this interface is responsible for persisting/loading the registry; this task only
 * defines the folder record model, exclude matching, and path-conflict / marker-file logic, which
 * are independent of how the records are stored.
 */
public interface FolderRegistry {

    List<FolderRecord> findAll();

    Optional<FolderRecord> findById(String id);

    /**
     * Registers a new folder: validates the name/path (including rejecting nested or overlapping
     * paths against folders already in this registry) and writes the marker file into its root.
     *
     * @throws FolderPathConflictException if {@code folder}'s path is nested inside, or contains,
     *                                      another registered folder's path
     */
    FolderRecord add(FolderRecord folder) throws FolderPathConflictException;

    /** Replaces the stored record for {@code folder.id()}. Does not re-check path conflicts. */
    void update(FolderRecord folder);

    void remove(String id);
}
