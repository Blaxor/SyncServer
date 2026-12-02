package ro.deiutzentertainment.nodefilesync.server;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;

/** Rules for a device name chosen at enrollment. */
public final class DeviceNameRules {

    public static final int MAX_LENGTH = 63;

    private static final Pattern ALLOWED = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");

    private DeviceNameRules() {
    }

    /** Why the name cannot be used, or null if it can. {@code existingNames} are the enrolled devices' names. */
    public static String validate(String name, Collection<String> existingNames) {
        if (name == null || name.isEmpty()) {
            return "a device name is required";
        }
        if (name.length() > MAX_LENGTH) {
            return "is longer than " + MAX_LENGTH + " characters";
        }
        if (!ALLOWED.matcher(name).matches()) {
            return "may contain only ASCII letters, digits, '-', '_' and '.', and must start with a letter or digit";
        }
        String folded = name.toLowerCase(Locale.ROOT);
        for (String existing : existingNames) {
            if (existing.toLowerCase(Locale.ROOT).equals(folded)) {
                return "is already used by device '" + existing + "'";
            }
        }
        return null;
    }
}
