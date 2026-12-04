package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.name.WindowsNameValidator;

import java.text.Normalizer;
import java.util.Collection;

/** Checks the name of a new share: one path component, valid on Windows, unique on the server. */
public final class ShareNameRules {

    public static final int MAX_LENGTH = 63;

    private ShareNameRules() {
    }

    /** Returns the name in Unicode NFC form. */
    public static String normalize(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFC);
    }

    /**
     * @param name          the proposed share name
     * @param existingNames names of the shares the server already holds
     * @return null if the name is accepted, otherwise the reason it is refused
     */
    public static String validate(String name, Collection<String> existingNames) {
        if (name == null || name.isEmpty()) {
            return "the share name is empty";
        }
        String n = normalize(name);
        String windowsReason = WindowsNameValidator.validate(n);
        if (windowsReason != null) {
            return "the share name " + windowsReason;
        }
        if (n.startsWith(".")) {
            return "the share name must not start with a dot";
        }
        if (n.codePointCount(0, n.length()) > MAX_LENGTH) {
            return "the share name is longer than " + MAX_LENGTH + " characters";
        }
        String folded = WindowsNameValidator.caseFold(n);
        for (String existing : existingNames) {
            if (WindowsNameValidator.caseFold(normalize(existing)).equals(folded)) {
                return "a share named '" + existing + "' already exists";
            }
        }
        return null;
    }
}
