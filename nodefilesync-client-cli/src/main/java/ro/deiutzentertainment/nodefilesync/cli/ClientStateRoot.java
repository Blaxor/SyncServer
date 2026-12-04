package ro.deiutzentertainment.nodefilesync.cli;

import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;

import java.nio.file.Path;

/** The client state folder the commands use: the per-OS default, or a folder set by a test. */
public final class ClientStateRoot {

    private static volatile Path override;

    private ClientStateRoot() {
    }

    /** Points every command at this client state folder instead of the per-OS default; null resets it. */
    public static void setForTesting(Path root) {
        override = root;
    }

    public static Path get() {
        return override != null ? override : new StateDirectory().root();
    }
}
