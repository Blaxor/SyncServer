package ro.deiutzentertainment.nodefilesync.server;

/**
 * The answer to a request to create a share on the server.
 *
 * @param folderId the new share's id, or null if refused
 * @param refusal  why the share was refused, or null if it was created
 */
public record JoinResult(String folderId, String refusal) {

    static JoinResult joined(String folderId) {
        return new JoinResult(folderId, null);
    }

    static JoinResult refused(String reason) {
        return new JoinResult(null, reason);
    }
}
