package ro.deiutzentertainment.nodefilesync.server;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;

/** Decides where on the server a share's files may live. */
public final class ServerFolderPathRules {

    public static final String LOST_AND_FOUND = "lost+found";
    public static final String TEMP_DIR_NAME = ".nodefilesync-tmp";

    private final Path filesMount;
    private final Path stateDir;
    private final Set<Path> mountRoots;

    /**
     * @param filesMount the volume that holds shares by default
     * @param stateDir   the server's own state folder; shares may not overlap it
     * @param mountRoots other mounted volumes a share may occupy as a whole
     */
    public ServerFolderPathRules(Path filesMount, Path stateDir, Set<Path> mountRoots) {
        this.filesMount = clean(filesMount);
        this.stateDir = clean(stateDir);
        this.mountRoots = mountRoots.stream().map(ServerFolderPathRules::clean).collect(Collectors.toUnmodifiableSet());
    }

    static Path clean(Path p) {
        return p.toAbsolutePath().normalize();
    }

    public Path filesMount() {
        return filesMount;
    }

    /** Scratch space on the files mount, used while files are written; never a share. */
    public Path temporaryDirectory() {
        return filesMount.resolve(TEMP_DIR_NAME);
    }

    public boolean isMountRoot(Path p) {
        return mountRoots.contains(clean(p));
    }

    /**
     * @param candidate   the folder to hold a share
     * @param otherShares where the other shares live
     * @return null if the folder may hold the share, otherwise the reason it may not
     */
    public String validate(Path candidate, Collection<Path> otherShares) {
        Path c = clean(candidate);
        if (!Files.isDirectory(c, LinkOption.NOFOLLOW_LINKS)) {
            return c + " does not exist or is not a folder";
        }
        if (c.equals(filesMount)) {
            return c + " is the files volume itself; use a folder inside it";
        }
        if (c.startsWith(temporaryDirectory())) {
            return c + " is reserved for temporary files";
        }
        if (c.startsWith(stateDir) || stateDir.startsWith(c)) {
            return c + " overlaps the server state folder " + stateDir;
        }
        boolean isMountRoot = mountRoots.contains(c);
        for (Path root : mountRoots) {
            if (!root.equals(c) && c.startsWith(root)) {
                return c + " is inside the mounted volume " + root + "; use the volume root itself";
            }
            if (!root.equals(c) && root.startsWith(c)) {
                return c + " contains the mounted volume " + root;
            }
        }
        if (!isMountRoot && !c.startsWith(filesMount)) {
            return c + " is not on a mounted volume, so its files would be lost when the container is recreated;"
                    + " put it under " + filesMount + " or mount a volume there";
        }
        for (Path share : otherShares) {
            Path s = clean(share);
            if (c.startsWith(s) || s.startsWith(c)) {
                return c + " overlaps the share at " + s;
            }
        }
        if (!Files.isWritable(c)) {
            return c + " is not writable";
        }
        return null;
    }

    /** Whether a folder has no entries other than lost+found. A missing folder counts as empty. */
    public static boolean isEmptyIgnoringLostFound(Path dir) {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return true;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(dir)) {
            for (Path e : entries) {
                if (!e.getFileName().toString().equals(LOST_AND_FOUND)) {
                    return false;
                }
            }
            return true;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
