package ro.deiutzentertainment.nodefilesync.core.folder;

/**
 * Normalizes a raw, user-typed exclude pattern before it is stored.
 *
 * <p>Per the v1 design (section 5): a typed {@code \} is stored as {@code /} (so a Windows-style
 * path pasted into {@code --exclude} becomes a gitignore-style one), but gitignore escapes such as
 * {@code \#}, {@code \!}, {@code \[}, {@code \]} and {@code \ } (escaped space) are kept as written,
 * since they give a special character its literal meaning rather than acting as a path separator.
 */
public final class ExcludePatternNormalizer {

    /// Characters that, when preceded by a backslash, form a recognised gitignore escape and are
    /// therefore kept as a backslash-escape rather than turned into a path separator.
    private static final String GITIGNORE_ESCAPABLE = "#! []\\";

    private ExcludePatternNormalizer() {
    }

    public static String normalize(String rawPattern) {
        if (rawPattern == null || rawPattern.isEmpty()) {
            return rawPattern;
        }
        StringBuilder out = new StringBuilder(rawPattern.length());
        int i = 0;
        int length = rawPattern.length();
        while (i < length) {
            char c = rawPattern.charAt(i);
            if (c == '\\') {
                char next = i + 1 < length ? rawPattern.charAt(i + 1) : '\0';
                if (next != '\0' && GITIGNORE_ESCAPABLE.indexOf(next) >= 0) {
                    out.append('\\').append(next);
                    i += 2;
                    continue;
                }
                out.append('/');
                i += 1;
                continue;
            }
            out.append(c);
            i += 1;
        }
        return out.toString();
    }
}
