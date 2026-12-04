package ro.deiutzentertainment.nodefilesync.core.sync;

/**
 * One side's view of a file at a point in time: its content hash and UTC modification time.
 * Used for the local manifest, the remote manifest, and the last-synced record alike, so
 * {@link ChangeDetector} compares all three the same way regardless of where they came from.
 *
 * @param hash               SHA-256 content hash (the manifest/last-synced file checksum)
 * @param modifiedTimeMillis UTC last-modified time in epoch millis
 */
public record FileSnapshot(byte[] hash, long modifiedTimeMillis) {
}
