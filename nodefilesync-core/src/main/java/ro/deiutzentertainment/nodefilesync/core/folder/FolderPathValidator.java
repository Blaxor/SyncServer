package ro.deiutzentertainment.nodefilesync.core.folder;

import java.nio.file.Path;
import java.util.Collection;

/**
 * Rejects a new folder path that is nested inside, equal to, or contains an already-registered
 * folder's path.
 */
final class FolderPathValidator {

    private FolderPathValidator() {
    }

    static void checkNoConflict(Path candidate, Collection<FolderRecord> existing) throws FolderPathConflictException {
        Path normalizedCandidate = candidate.toAbsolutePath().normalize();
        for (FolderRecord other : existing) {
            Path otherPath = other.localPath();
            if (normalizedCandidate.equals(otherPath)
                    || normalizedCandidate.startsWith(otherPath)
                    || otherPath.startsWith(normalizedCandidate)) {
                throw new FolderPathConflictException(
                        "Folder path " + normalizedCandidate + " overlaps with already-registered folder '"
                                + other.name() + "' at " + otherPath);
            }
        }
    }
}
