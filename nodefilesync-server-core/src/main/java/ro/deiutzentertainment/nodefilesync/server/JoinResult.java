package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.error.Refusal;

/**
 * The answer to a request to create a share on the server.
 *
 * @param folderId the new share's id, or null if refused
 * @param refusal  why the share was refused, or null if it was created
 */
public record JoinResult(String folderId, Refusal refusal) {

    static JoinResult joined(String folderId) {
        return new JoinResult(folderId, null);
    }

    static JoinResult refused(Refusal refusal) {
        return new JoinResult(null, refusal);
    }
}
