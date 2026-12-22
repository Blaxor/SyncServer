package ro.deiutzentertainment.nodefilesync.core.watch;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Keeps one folder watched: starts the watch, starts it again when it broke, and tells the person once when
 * the folder cannot be watched and once when watching works again.
 */
public final class WatchKeeper {

    private final String name;
    private final PrintStream out;
    private final PrintStream err;
    private volatile FolderWatcher watcher;
    private boolean warned;

    public WatchKeeper(String name, PrintStream out, PrintStream err) {
        this.name = name;
        this.out = out;
        this.err = err;
    }

    /** True while a watch is running. */
    public boolean watching() {
        return watcher != null;
    }

    /** Starts a watch on the folder unless a working one runs; a folder that cannot be watched is only reported. */
    public void ensure(Path root, Consumer<String> listener) {
        FolderWatcher running = watcher;
        if (running != null && !running.broken()) {
            return;
        }
        close();
        try {
            watcher = FolderWatcher.start(root, listener);
            if (warned) {
                out.println(name + ": watching again");
            }
            warned = false;
        } catch (IOException | RuntimeException e) {
            if (!warned) {
                err.println(name + ": cannot watch " + root + " (" + e.getMessage()
                        + "); changes are found by the rescan");
            }
            warned = true;
        }
    }

    /** Stops the watch, if one runs. */
    public void close() {
        FolderWatcher old = watcher;
        watcher = null;
        if (old != null) {
            old.close();
        }
    }
}
