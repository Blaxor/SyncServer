package ro.deiutzentertainment.nodefilesync.cli.agent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the sync itself wrote into a folder, so the watcher can tell its own writes from the person's. A path
 * counts as written by the sync while it still looks as it did right after the sync wrote it: same kind, size
 * and modified time, or still absent after a removal.
 */
final class OwnWrites {

    private record Look(boolean exists, boolean directory, long size, long modifiedMillis) {
    }

    private final Path root;
    private final Map<String, Look> written = new ConcurrentHashMap<>();

    OwnWrites(Path root) {
        this.root = root;
    }

    /** The sync just created, replaced or removed this path; the folders above it count too. */
    void wrote(String relativePath) {
        for (String path = relativePath; !path.isEmpty(); path = parentOf(path)) {
            written.put(path, look(path));
        }
    }

    /** True when the path still looks as the sync left it. */
    boolean isOwn(String relativePath) {
        Look then = written.get(relativePath);
        if (then == null) {
            return false;
        }
        if (then.equals(look(relativePath))) {
            return true;
        }
        written.remove(relativePath, then);
        return false;
    }

    private Look look(String relativePath) {
        Path path = root.resolve(relativePath);
        try {
            BasicFileAttributes a = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return new Look(true, a.isDirectory(), a.isDirectory() ? 0 : a.size(),
                    a.isDirectory() ? 0 : a.lastModifiedTime().toMillis());
        } catch (IOException e) {
            return new Look(false, false, 0, 0);
        }
    }

    private static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }
}
