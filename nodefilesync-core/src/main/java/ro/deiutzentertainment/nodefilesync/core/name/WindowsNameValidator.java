package ro.deiutzentertainment.nodefilesync.core.name;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * The one shared Windows-name rule (design doc §2 "Windows names"), applied to every path
 * component (file or folder name, not a full path) in every share, including Linux-only
 * ones, so a name that would be unsyncable to a Windows device is refused everywhere
 * consistently. The sending device and the server both run this same rule; only the
 * offending entry (a folder together with its content) is refused, never the whole sync.
 *
 * <p>Case-only clashes between sibling names are a separate, stateful check -- see
 * {@link #pickCaseClashWinner}, used once a scan has already found two components that
 * fold to the same name.
 */
public final class WindowsNameValidator {

    private static final int MAX_NAME_BYTES = 255;

    private WindowsNameValidator() {
    }

    private static final Set<String> RESERVED_BASE = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
            // Superscript 1/2/3 forms, e.g. COM¹, LPT².
            "COM¹", "COM²", "COM³", "LPT¹", "LPT²", "LPT³"
    );

    /** True if the name is over the byte limit in UTF-8; only counts bytes when the length leaves it unclear. */
    private static boolean isLongerThanLimit(String component) {
        if (component.length() > MAX_NAME_BYTES) {
            return true;
        }
        if (component.length() * 3 <= MAX_NAME_BYTES) {
            return false;
        }
        return component.getBytes(StandardCharsets.UTF_8).length > MAX_NAME_BYTES;
    }

    /**
     * @return null if {@code component} is a valid path component; otherwise a short reason
     *         why it is refused (suitable for a {@code status} rename hint).
     */
    public static String validate(String component) {
        if (component == null || component.isEmpty()) {
            return "empty name";
        }
        if (component.equals(".") || component.equals("..")) {
            return "'" + component + "' is not a valid name";
        }
        if (isLongerThanLimit(component)) {
            return "longer than " + MAX_NAME_BYTES + " bytes in UTF-8";
        }
        for (int i = 0; i < component.length(); i++) {
            char c = component.charAt(i);
            if (c < 32 || c == 0) {
                return "contains a control character";
            }
            if (c == '<' || c == '>' || c == ':' || c == '"' || c == '|' || c == '?' || c == '*' || c == '\\' || c == '/') {
                return "contains the forbidden character '" + c + "'";
            }
        }
        if (component.charAt(component.length() - 1) == ' ' || component.charAt(component.length() - 1) == '.') {
            return "ends with a space or period";
        }
        String reservedCandidate = stripExtensionForReservedCheck(component).toUpperCase(Locale.ROOT);
        if (RESERVED_BASE.contains(reservedCandidate)) {
            return "'" + reservedCandidate + "' is a reserved device name";
        }
        return null;
    }

    public static boolean isValid(String component) {
        return validate(component) == null;
    }

    private static String stripExtensionForReservedCheck(String component) {
        int dot = component.indexOf('.');
        return dot < 0 ? component : component.substring(0, dot);
    }

    /** Unicode simple case folding of a path component, used to detect case-only clashes
     * between sibling names (design doc: "case-only clashes ... Unicode simple case
     * folding"). Each code point gets its simple (1:1, locale-independent) upper-case
     * mapping, so the sharp s stays a single character instead of becoming SS. */
    public static String caseFold(String component) {
        StringBuilder out = new StringBuilder(component.length());
        component.codePoints().forEach(cp -> out.appendCodePoint(Character.toUpperCase(cp)));
        return out.toString();
    }

    /**
     * Resolves a case-only clash between two sibling path components that fold to the same
     * name. Per the design doc: "the name already synced wins. If both are new in one scan,
     * the first in byte order of the full path wins."
     *
     * @param a               one candidate component
     * @param aAlreadySynced  whether {@code a} is the name already synced on this device
     * @param b               the other candidate component
     * @param bAlreadySynced  whether {@code b} is the name already synced on this device
     * @return the winning component; the other is refused
     */
    public static String pickCaseClashWinner(String a, boolean aAlreadySynced, String b, boolean bAlreadySynced) {
        if (aAlreadySynced && !bAlreadySynced) {
            return a;
        }
        if (bAlreadySynced && !aAlreadySynced) {
            return b;
        }
        // Neither (or, inconsistently, both) already synced: first in byte order wins.
        return compareByBytes(a, b) <= 0 ? a : b;
    }

    private static int compareByBytes(String a, String b) {
        byte[] ba = a.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] bb = b.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        int len = Math.min(ba.length, bb.length);
        for (int i = 0; i < len; i++) {
            int cmp = (ba[i] & 0xFF) - (bb[i] & 0xFF);
            if (cmp != 0) {
                return cmp;
            }
        }
        return ba.length - bb.length;
    }
}
