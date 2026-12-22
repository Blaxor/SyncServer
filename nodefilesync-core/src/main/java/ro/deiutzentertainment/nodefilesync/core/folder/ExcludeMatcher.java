package ro.deiutzentertainment.nodefilesync.core.folder;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Matches relative paths against one folder's `.gitignore`-style exclude list.
 *
 * <p>Rules (v1 design, section 5):
 * <ul>
 *   <li>the last matching pattern wins;</li>
 *   <li>{@code !} re-includes, but never inside a parent directory that is itself excluded
 *   (exactly like gitignore: once a directory is skipped, nothing under it is looked at again);</li>
 *   <li>a trailing {@code /} matches directories only;</li>
 *   <li>symlinks are matched as links — a directory-only ({@code /}-suffixed) pattern never
 *   matches a symlink, even one pointing at a directory.</li>
 * </ul>
 *
 * <p>Patterns must already be normalized with {@link ExcludePatternNormalizer} before being
 * passed here (the folder record stores them normalized).
 */
public final class ExcludeMatcher {

    private final List<ExcludeRule> rules;

    private ExcludeMatcher(List<ExcludeRule> rules) {
        this.rules = rules;
    }

    public static ExcludeMatcher compile(List<String> storedPatterns, CaseSensitivity caseSensitivity) {
        List<ExcludeRule> compiled = new ArrayList<>();
        for (String pattern : storedPatterns) {
            if (pattern == null || pattern.isEmpty() || pattern.isBlank() || pattern.startsWith("#")) {
                continue;
            }
            compiled.add(ExcludeRule.compile(pattern, caseSensitivity));
        }
        return new ExcludeMatcher(compiled);
    }

    /**
     * @param relativePath slash-separated path from the folder root, e.g. {@code "dir/sub/file.txt"}
     * @param isDirectory  whether the final entry is a directory
     * @param isSymlink    whether the final entry is a symlink
     */
    public boolean isExcluded(String relativePath, boolean isDirectory, boolean isSymlink) {
        return decide(relativePath, isDirectory, isSymlink).excluded();
    }

    /**
     * Same decision as {@link #isExcluded}, but also reports the pattern (exactly as stored)
     * that decided it, for a human-facing explanation such as {@code check <path>}. {@code
     * winningPattern()} is {@code null} when no pattern on the path matched at all (nothing
     * excluded it).
     */
    public Decision decide(String relativePath, boolean isDirectory, boolean isSymlink) {
        String nfcPath = Normalizer.isNormalized(relativePath, Normalizer.Form.NFC)
                ? relativePath
                : Normalizer.normalize(relativePath, Normalizer.Form.NFC);
        String[] parts = nfcPath.split("/");
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                cur.append('/');
            }
            cur.append(parts[i]);
            boolean isLast = i == parts.length - 1;
            boolean dirForThisLevel = !isLast || isDirectory;
            boolean symlinkForThisLevel = isLast && isSymlink;

            ExcludeRule winner = evaluate(cur.toString(), parts[i], dirForThisLevel, symlinkForThisLevel);
            if (winner != null && !winner.isNegate()) {
                // A directory on the path is excluded: nothing below it can be re-included.
                return new Decision(true, winner.rawPattern());
            }
            if (isLast) {
                return new Decision(false, winner == null ? null : winner.rawPattern());
            }
        }
        return new Decision(false, null);
    }

    private ExcludeRule evaluate(String fullPath, String baseName, boolean isDirectory, boolean isSymlink) {
        ExcludeRule lastMatch = null;
        for (ExcludeRule rule : rules) {
            if (rule.matches(fullPath, baseName, isDirectory, isSymlink)) {
                lastMatch = rule;
            }
        }
        return lastMatch;
    }

    /** @param excluded whether the path is excluded; {@code winningPattern} is the stored
     *                  pattern text that decided it, or {@code null} if nothing matched. */
    public record Decision(boolean excluded, String winningPattern) {
    }
}
