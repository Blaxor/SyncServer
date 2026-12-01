package ro.deiutzentertainment.nodefilesync.core.sync;

import java.util.Arrays;
import java.util.Optional;

/**
 * Three-way comparison of a file's local, remote and last-synced state (design doc §4,
 * "change detection and newest-wins merge"). Deletions are out of scope here (D4); every
 * {@link FileSnapshot} passed in is assumed to currently exist on that side.
 *
 * <p>A side "changed" a file when its current hash differs from the last-synced hash (or there
 * is no last-synced record at all, i.e. the file is new) -- never by comparing modification
 * times. A file copied in with an old timestamp still has a different hash from what was last
 * synced, so it is still detected as a change; modification time is only consulted to pick a
 * winner when <em>both</em> sides changed.
 */
public final class ChangeDetector {

    /**
     * @param local      the file's current state on this device
     * @param remote     the file's current state as last reported by the other side
     * @param lastSynced what this device last synced for this file, or empty if it was never
     *                   synced before (the file is new on whichever side(s) have it)
     */
    public SyncAction decide(FileSnapshot local, FileSnapshot remote, Optional<FileSnapshot> lastSynced) {
        boolean localChanged = lastSynced.isEmpty() || !sameContent(local, lastSynced.get());
        boolean remoteChanged = lastSynced.isEmpty() || !sameContent(remote, lastSynced.get());

        if (!localChanged && !remoteChanged) {
            return SyncAction.NONE;
        }
        if (localChanged && !remoteChanged) {
            return SyncAction.UPLOAD;
        }
        if (remoteChanged && !localChanged) {
            return SyncAction.DOWNLOAD;
        }

        // Both changed. If they ended up with the same content, there is nothing to transfer.
        if (sameContent(local, remote)) {
            return SyncAction.NONE;
        }
        // Newest wins on the whole file; a tie keeps the local copy (stable, arbitrary default).
        return remote.modifiedTimeMillis() > local.modifiedTimeMillis() ? SyncAction.DOWNLOAD : SyncAction.UPLOAD;
    }

    private static boolean sameContent(FileSnapshot a, FileSnapshot b) {
        return Arrays.equals(a.hash(), b.hash());
    }
}
