package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderNameRules;

import java.util.Collection;

/** Checks the name of a new share: parts joined by '/', each valid on Windows, unique and not nested. */
public final class ShareNameRules {

    public static final int MAX_LENGTH = FolderNameRules.MAX_PART_LENGTH;

    private ShareNameRules() {
    }

    /** Returns the name in Unicode NFC form with '/' as the separator. */
    public static String normalize(String name) {
        return FolderNameRules.normalize(name);
    }

    /**
     * @param name          the proposed share name
     * @param existingNames names of the shares the server already holds
     * @return null if the name is accepted, otherwise why it is refused
     */
    public static Refusal validate(String name, Collection<String> existingNames) {
        return FolderNameRules.validate(name, existingNames);
    }
}
