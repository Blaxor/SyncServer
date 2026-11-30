package ro.deiutzentertainment.nodefilesync.core.folder;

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
        String[] parts = relativePath.split("/");
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                cur.append('/');
            }
            cur.append(parts[i]);
            boolean isLast = i == parts.length - 1;
            boolean dirForThisLevel = !isLast || isDirectory;
            boolean symlinkForThisLevel = isLast && isSymlink;

            boolean excludedHere = evaluate(cur.toString(), parts[i], dirForThisLevel, symlinkForThisLevel);
            if (excludedHere) {
                if (isLast) {
                    return true;
                }
                // A directory on the path is excluded: nothing below it can be re-included.
                return true;
            }
            if (isLast) {
                return false;
            }
        }
        return false;
    }

    private boolean evaluate(String fullPath, String baseName, boolean isDirectory, boolean isSymlink) {
        boolean excluded = false;
        for (ExcludeRule rule : rules) {
            if (rule.matches(fullPath, baseName, isDirectory, isSymlink)) {
                excluded = !rule.isNegate();
            }
        }
        return excluded;
    }
}
