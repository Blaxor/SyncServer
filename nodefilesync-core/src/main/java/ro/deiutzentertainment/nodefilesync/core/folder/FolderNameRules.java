package ro.deiutzentertainment.nodefilesync.core.folder;

import ro.deiutzentertainment.nodefilesync.core.name.WindowsNameValidator;

import java.text.Normalizer;
import java.util.Collection;

/**
 * Checks the name of a folder shared with the server. A name is one or more parts joined by
 * {@code /} at any depth (for example {@code project/in-sky}); every part must be a valid
 * Windows name. The name must be unique ignoring case and must not sit inside, or contain,
 * another name.
 */
public final class FolderNameRules {

    public static final int MAX_PART_LENGTH = 63;

    private FolderNameRules() {
    }

    /** Returns the name in Unicode NFC form with every {@code \} turned into {@code /}. */
    public static String normalize(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC).replace('\\', '/');
    }

    /**
     * @param name          the proposed name
     * @param existingNames names already taken
     * @return null if the name is accepted, otherwise the reason it is refused
     */
    public static String validate(String name, Collection<String> existingNames) {
        if (name == null || name.isEmpty()) {
            return "the share name is empty";
        }
        String n = normalize(name);
        if (n.startsWith("/") || n.endsWith("/")) {
            return "the share name must not start or end with a separator";
        }
        for (String part : n.split("/", -1)) {
            String reason = validatePart(part);
            if (reason != null) {
                return reason;
            }
        }
        String folded = fold(n);
        for (String existing : existingNames) {
            String other = fold(normalize(existing));
            if (other.equals(folded)) {
                return "a share named '" + existing + "' already exists";
            }
            if (folded.startsWith(other + "/")) {
                return "the share name is inside the share '" + existing + "'";
            }
            if (other.startsWith(folded + "/")) {
                return "the share name contains the share '" + existing + "'";
            }
        }
        return null;
    }

    private static String validatePart(String part) {
        if (part.isEmpty()) {
            return "the share name has an empty part";
        }
        String windowsReason = WindowsNameValidator.validate(part);
        if (windowsReason != null) {
            return "the share name " + windowsReason;
        }
        if (part.startsWith(".")) {
            return "the share name must not start a part with a dot";
        }
        if (part.codePointCount(0, part.length()) > MAX_PART_LENGTH) {
            return "the share name has a part longer than " + MAX_PART_LENGTH + " characters";
        }
        return null;
    }

    private static String fold(String name) {
        return WindowsNameValidator.caseFold(name);
    }
}
