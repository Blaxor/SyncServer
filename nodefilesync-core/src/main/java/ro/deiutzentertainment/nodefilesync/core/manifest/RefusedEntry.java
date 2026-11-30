package ro.deiutzentertainment.nodefilesync.core.manifest;

/** One manifest entry (and, if it was a folder, everything under it) that {@link
 * ManifestBuilder} left out, with why. Only the offending entry is refused -- the rest of
 * the scan still succeeds (design doc §2: "Only the offending entry is not synced"). */
public record RefusedEntry(String relativePath, String reason) {
}
