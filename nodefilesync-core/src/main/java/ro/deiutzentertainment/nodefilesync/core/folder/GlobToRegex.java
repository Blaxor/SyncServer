package ro.deiutzentertainment.nodefilesync.core.folder;

/**
 * Converts a (already backslash-normalized) gitignore-style glob into a Java regex that matches
 * the whole input string ({@code Matcher#matches()} semantics).
 *
 * <p>Supported: {@code *} (any run of characters except {@code /}), {@code **} (any run of
 * characters, including {@code /}, i.e. any number of path segments), {@code ?} (one character
 * except {@code /}), {@code [...]} character classes (gitignore's {@code [!...]} negation is
 * translated to {@code [^...]}), and the gitignore escapes {@code \#}, {@code \!}, {@code \ } and
 * {@code \\}, which are taken literally.
 */
final class GlobToRegex {

    private GlobToRegex() {
    }

    static String convert(String glob) {
        StringBuilder regex = new StringBuilder();
        int i = 0;
        int length = glob.length();
        while (i < length) {
            char c = glob.charAt(i);
            switch (c) {
                case '*' -> {
                    if (i + 1 < length && glob.charAt(i + 1) == '*') {
                        regex.append(".*");
                        i += 2;
                        // Swallow an immediately following '/' so "**/" behaves as "zero or more
                        // leading segments" rather than requiring a literal slash after match.
                        if (i < length && glob.charAt(i) == '/') {
                            i += 1;
                        }
                    } else {
                        regex.append("[^/]*");
                        i += 1;
                    }
                }
                case '?' -> {
                    regex.append("[^/]");
                    i += 1;
                }
                case '[' -> {
                    int end = glob.indexOf(']', i + 1);
                    if (end < 0) {
                        regex.append("\\[");
                        i += 1;
                    } else {
                        String body = glob.substring(i + 1, end);
                        if (body.startsWith("!")) {
                            body = "^" + body.substring(1);
                        }
                        regex.append('[').append(body).append(']');
                        i = end + 1;
                    }
                }
                case '\\' -> {
                    char next = i + 1 < length ? glob.charAt(i + 1) : '\0';
                    if (next != '\0') {
                        regex.append(Character.isLetterOrDigit(next) ? String.valueOf(next) : "\\" + next);
                        i += 2;
                    } else {
                        regex.append("\\\\");
                        i += 1;
                    }
                }
                default -> {
                    if ("\\.^$|()+{}".indexOf(c) >= 0) {
                        regex.append('\\').append(c);
                    } else {
                        regex.append(c);
                    }
                    i += 1;
                }
            }
        }
        return regex.toString();
    }
}
