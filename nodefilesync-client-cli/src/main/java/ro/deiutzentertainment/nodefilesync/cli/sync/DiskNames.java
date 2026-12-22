package ro.deiutzentertainment.nodefilesync.cli.sync;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;

/**
 * Finds where a synced path really is on disk. Synced paths use composed (NFC) Unicode names, but a file may be
 * stored under the decomposed (NFD) form of the same name. Each folder is listed at most once per instance.
 */
final class DiskNames {

    private final Path root;
    /** For each listed folder, its entries by composed name. */
    private final Map<Path, Map<String, Path>> listings = new HashMap<>();

    DiskNames(Path root) {
        this.root = root;
    }

    /** The path on disk for a synced relative path; the plain path when nothing is stored under another form. */
    Path path(String relative) {
        Path exact = root.resolve(relative);
        if (Files.exists(exact, LinkOption.NOFOLLOW_LINKS)) {
            return exact;
        }
        Path current = root;
        for (String part : relative.split("/")) {
            Path next = current.resolve(part);
            if (!Files.exists(next, LinkOption.NOFOLLOW_LINKS)) {
                Path stored = listing(current).get(part);
                if (stored != null && Files.exists(stored, LinkOption.NOFOLLOW_LINKS)) {
                    next = stored;
                }
            }
            current = next;
        }
        return current;
    }

    /** The path on disk for a synced relative path, relative to the folder root and written with slashes. */
    String relative(String relative) {
        return root.relativize(path(relative)).toString().replace('\\', '/');
    }

    private Map<String, Path> listing(Path dir) {
        return listings.computeIfAbsent(dir, d -> {
            Map<String, Path> byName = new HashMap<>();
            if (!Files.isDirectory(d, LinkOption.NOFOLLOW_LINKS)) {
                return byName;
            }
            try (DirectoryStream<Path> names = Files.newDirectoryStream(d)) {
                for (Path p : names) {
                    byName.putIfAbsent(Normalizer.normalize(p.getFileName().toString(), Normalizer.Form.NFC), p);
                }
            } catch (IOException e) {
                return byName;
            }
            return byName;
        });
    }
}
