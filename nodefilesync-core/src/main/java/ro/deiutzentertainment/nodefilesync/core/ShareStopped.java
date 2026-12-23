package ro.deiutzentertainment.nodefilesync.core;

/** The answer a device gets when the server has stopped a share because its folder or marker is missing. */
public final class ShareStopped {

    /** The description the server gives with its failed-precondition answer for a stopped share. */
    public static final String DESCRIPTION = "the server stopped this share, ask the server owner";

    private ShareStopped() {
    }
}
