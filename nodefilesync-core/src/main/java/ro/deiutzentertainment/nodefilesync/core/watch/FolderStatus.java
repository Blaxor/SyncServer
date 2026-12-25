package ro.deiutzentertainment.nodefilesync.core.watch;

import java.time.Instant;
import java.util.List;

/**
 * What the agent knows about one folder it keeps in sync.
 *
 * @param name     the folder's name
 * @param state    {@code syncing} while a sync runs, {@code changing} while a change waits out the send delay,
 *                 {@code retrying} while the server cannot be reached or files
 *                 are not ready, otherwise {@code idle}
 * @param notReady files that were locked or still changing at the last sync, sorted
 * @param changing the not ready files that have stayed so for the changing time or longer
 * @param waiting  downloaded files waiting to replace a local file that is open
 * @param skippedDevices other devices the last sync stopped downloading from because they failed
 * @param problem  why the last sync or check failed, or empty
 * @param watching false when the folder could not be watched and only checks and rescans find changes
 * @param lastSync when the last sync finished, or null when none has yet
 */
public record FolderStatus(String name, String state, List<String> notReady, List<String> changing,
                           List<String> waiting, List<String> skippedDevices, String problem, boolean watching,
                           Instant lastSync) {
}
