package ro.deiutzentertainment.nodefilesync.core;

/** How the server tells a device that a share was ended and its id will never be used again. */
public final class ShareRetired {

    /** The description the server gives with its failed-precondition answer for a retired share. */
    public static final String DESCRIPTION = "this share was ended by the administrator and its id is retired";

    private ShareRetired() {
    }
}
