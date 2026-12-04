package ro.deiutzentertainment.nodefilesync.core;

/** The version of the client-server protocol this build speaks. */
public final class ProtocolVersion {

    public static final int CURRENT = 1;

    private ProtocolVersion() {
    }

    public static boolean isSupported(int version) {
        return version == CURRENT;
    }
}
