package ro.deiutzentertainment.nodefilesync.core.folder;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * One compiled line of a `.gitignore`-style exclude list.
 */
final class ExcludeRule {

    private final String rawPattern;
    private final boolean negate;
    private final boolean dirOnly;
    private final boolean matchFullPath;
    private final Pattern regex;

    private ExcludeRule(String rawPattern, boolean negate, boolean dirOnly, boolean matchFullPath, Pattern regex) {
        this.rawPattern = rawPattern;
        this.negate = negate;
        this.dirOnly = dirOnly;
        this.matchFullPath = matchFullPath;
        this.regex = regex;
    }

    static ExcludeRule compile(String storedPattern, CaseSensitivity caseSensitivity) {
        String pattern = Normalizer.normalize(storedPattern, Normalizer.Form.NFC);
        boolean negate = false;
        if (pattern.startsWith("!")) {
            negate = true;
            pattern = pattern.substring(1);
        }
        boolean dirOnly = pattern.endsWith("/") && !pattern.endsWith("\\/");
        if (dirOnly) {
            pattern = pattern.substring(0, pattern.length() - 1);
        }
        boolean anchoredLeading = pattern.startsWith("/");
        if (anchoredLeading) {
            pattern = pattern.substring(1);
        }
        boolean matchFullPath = anchoredLeading || pattern.contains("/");

        int flags = caseSensitivity == CaseSensitivity.CASE_INSENSITIVE ? Pattern.CASE_INSENSITIVE : 0;
        Pattern regex = Pattern.compile(GlobToRegex.convert(pattern), flags);
        return new ExcludeRule(storedPattern, negate, dirOnly, matchFullPath, regex);
    }

    /**
     * @param fullPath  the slash-separated path from the folder root to the entry being tested
     * @param baseName  the last component of {@code fullPath}
     * @param isDirectory whether the entry is a directory (symlinks are never directories here)
     * @param isSymlink whether the entry is a symlink
     */
    boolean matches(String fullPath, String baseName, boolean isDirectory, boolean isSymlink) {
        if (dirOnly && (!isDirectory || isSymlink)) {
            // Symlinks are matched as links: a trailing-slash (folder-only) pattern never matches
            // a symlink, even one that points at a directory.
            return false;
        }
        String target = matchFullPath ? fullPath : baseName;
        return regex.matcher(target).matches();
    }

    boolean isNegate() {
        return negate;
    }

    String rawPattern() {
        return rawPattern;
    }
}
