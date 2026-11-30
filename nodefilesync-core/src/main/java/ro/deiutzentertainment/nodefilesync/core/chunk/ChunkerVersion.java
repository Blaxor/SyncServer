package ro.deiutzentertainment.nodefilesync.core.chunk;

/**
 * A chunker version fixes the FastCDC size limits a manifest was built with. The manifest
 * records the version (see {@code TMetadata.chunker_version}); a reader that does not
 * recognise, or does not match, the version a manifest was built with refuses it outright
 * (NFILESYNC-7 scope) rather than guessing at compatible boundaries. Changing the version
 * re-transfers every file, by design (design doc §3).
 *
 * <p><b>Placeholder defaults (2026-11-30):</b> {@link #V1} picks sizes for typical game-save
 * files (low-single-digit MB to tens of MB per file, per the design doc's example use case),
 * not from a measurement of real save files -- none were available in this environment. The
 * design doc's "Open points" §11 lists "D1: chunk size limits (measured)" as still open;
 * revisit these numbers, and bump to a new {@code ChunkerVersion} if they change, once real
 * game saves can be measured.
 */
public enum ChunkerVersion {

    /** Placeholder defaults pending measurement on real game saves (see class javadoc). */
    V1(1, 16 * 1024, 64 * 1024, 256 * 1024);

    private final int id;
    private final int minChunkSize;
    private final int averageChunkSize;
    private final int maxChunkSize;

    ChunkerVersion(int id, int minChunkSize, int averageChunkSize, int maxChunkSize) {
        this.id = id;
        this.minChunkSize = minChunkSize;
        this.averageChunkSize = averageChunkSize;
        this.maxChunkSize = maxChunkSize;
    }

    public int id() {
        return id;
    }

    public int minChunkSize() {
        return minChunkSize;
    }

    public int averageChunkSize() {
        return averageChunkSize;
    }

    public int maxChunkSize() {
        return maxChunkSize;
    }

    /** The version this build's chunker writes new manifests with. */
    public static ChunkerVersion current() {
        return V1;
    }

    public static ChunkerVersion fromId(int id) {
        for (ChunkerVersion version : values()) {
            if (version.id == id) {
                return version;
            }
        }
        throw new ChunkerVersionMismatchException(id);
    }
}
