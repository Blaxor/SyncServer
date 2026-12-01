package ro.deiutzentertainment.nodefilesync.core.sync;

/** What to do with a file after comparing its local, remote and last-synced state. */
public enum SyncAction {
    /** Neither side changed it since the last sync (or both changed it to the same content). */
    NONE,
    /** The local copy changed (or is new) and the remote side did not; send it. */
    UPLOAD,
    /** The remote copy changed (or is new) and the local side did not; fetch it. */
    DOWNLOAD
}
