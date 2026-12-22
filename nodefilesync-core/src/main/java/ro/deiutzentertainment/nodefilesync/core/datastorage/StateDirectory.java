package ro.deiutzentertainment.nodefilesync.core.datastorage;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Resolves the per-OS state directory for this device's NodeFileSync client state, per the v1
 * design (section 3): {@code %LOCALAPPDATA%\NodeFileSync\} on Windows,
 * {@code ~/.local/share/nodefilesync/} elsewhere. This directory lives outside any synced
 * folder and holds {@code targets.pb}, {@code pending.pb}, {@code index.pb} and one
 * {@code folders/<id>/} subdirectory per folder (holding that folder's {@code last_synced.pb}).
 *
 * <p>The previous code ({@code ApplicationDataHelper}) used {@code System.getenv("LOCALAPPDATA")}
 * unconditionally, which is {@code null} on Linux/macOS. This resolves per OS instead, and falls
 * back sensibly if {@code LOCALAPPDATA} is unset on Windows.
 */
@Slf4j
public final class StateDirectory {

    private final Path root;

    public StateDirectory() {
        this(resolveDefaultRoot());
    }

    /** Package-visible for tests: lets tests point the state directory at a temp folder. */
    public StateDirectory(Path root) {
        this.root = root.toAbsolutePath().normalize();
        ensureDirectory(this.root);
    }

    static Path resolveDefaultRoot() {
        String osName = System.getProperty("os.name", "").toLowerCase();
        if (osName.contains("win")) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData == null || localAppData.isBlank()) {
                // LOCALAPPDATA is reliably set by Windows for an interactive user session; this
                // only covers the unusual case where it is missing.
                localAppData = Paths.get(userHome(), "AppData", "Local").toString();
            }
            return Paths.get(localAppData, "NodeFileSync");
        }
        String xdgDataHome = System.getenv("XDG_DATA_HOME");
        if (xdgDataHome != null && !xdgDataHome.isBlank()) {
            return Paths.get(xdgDataHome, "nodefilesync");
        }
        return Paths.get(userHome(), ".local", "share", "nodefilesync");
    }

    private static String userHome() {
        String home = System.getProperty("user.home");
        if (home == null || home.isBlank()) {
            throw new IllegalStateException("Cannot find the user home folder, so the state folder cannot be placed."
                    + " Set XDG_DATA_HOME or the user home.");
        }
        return home;
    }

    public Path root() {
        return root;
    }

    /** The top-level file {@code name} directly under the state root (e.g. {@code targets.pb}). */
    public Path file(String name) {
        return root.resolve(name);
    }

    /** The per-folder state directory {@code folders/<folderId>/}, created if missing. */
    public Path folderDir(String folderId) {
        Path dir = root.resolve("folders").resolve(sanitize(folderId));
        ensureDirectory(dir);
        return dir;
    }

    /** A file named {@code name} inside this folder's state directory. */
    public Path folderFile(String folderId, String name) {
        return folderDir(folderId).resolve(name);
    }

    private static String sanitize(String folderId) {
        if (folderId == null || folderId.isBlank()) {
            throw new IllegalArgumentException("folderId must not be blank");
        }
        return folderId;
    }

    private static void ensureDirectory(Path dir) {
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not create state directory " + dir, e);
        }
    }
}
