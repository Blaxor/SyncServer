package ro.deiutzentertainment.nodefilesync.core.folder;

/**
 * Whether exclude pattern matching treats path components case-sensitively.
 *
 * <p>Per the v1 design (section 5, "Sync rules"): case-insensitive on Windows,
 * case-sensitive on Linux.
 */
public enum CaseSensitivity {
    CASE_SENSITIVE,
    CASE_INSENSITIVE;

    /** Picks the mode for the OS this JVM is running on. */
    public static CaseSensitivity forCurrentOs() {
        String osName = System.getProperty("os.name", "");
        return osName.toLowerCase().contains("win") ? CASE_INSENSITIVE : CASE_SENSITIVE;
    }
}
