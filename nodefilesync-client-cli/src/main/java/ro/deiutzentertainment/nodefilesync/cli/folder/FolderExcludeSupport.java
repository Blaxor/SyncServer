package ro.deiutzentertainment.nodefilesync.cli.folder;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludePatternNormalizer;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class FolderExcludeSupport {

    private FolderExcludeSupport() {
    }

    /** The patterns from repeated options plus those in a file (one per line, blanks skipped), normalised. */
    static List<String> collect(List<String> patterns, java.nio.file.Path file) throws java.io.IOException {
        List<String> normalized = new ArrayList<>();
        for (String raw : patterns) {
            normalized.add(ExcludePatternNormalizer.normalize(raw));
        }
        if (file != null) {
            for (String line : java.nio.file.Files.readAllLines(file)) {
                if (!line.isBlank()) {
                    normalized.add(ExcludePatternNormalizer.normalize(line));
                }
            }
        }
        return normalized;
    }

    static int add(String folderName, String rawPattern) {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> found = FolderLookup.byName(registry, folderName);
        if (found.isEmpty()) {
            System.err.println(ErrorCode.NO_SUCH_FOLDER.in("folder exclude add: no folder named '" + folderName + "'"));
            return 1;
        }
        String normalized = ExcludePatternNormalizer.normalize(rawPattern);

        List<String> updated = new ArrayList<>(found.get().excludes());
        if (!updated.contains(normalized)) {
            updated.add(normalized);
        }
        if (!tryCompile(updated)) {
            return 1;
        }
        registry.update(found.get().withExcludes(updated));
        System.out.println("Added exclude '" + normalized + "' to folder '" + found.get().name() + "'.");
        return 0;
    }

    static int remove(String folderName, String rawPattern) {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> found = FolderLookup.byName(registry, folderName);
        if (found.isEmpty()) {
            System.err.println(ErrorCode.NO_SUCH_FOLDER.in(
                    "folder exclude remove: no folder named '" + folderName + "'"));
            return 1;
        }
        String normalized = ExcludePatternNormalizer.normalize(rawPattern);
        List<String> updated = new ArrayList<>(found.get().excludes());
        if (!updated.remove(normalized)) {
            System.err.println(ErrorCode.EXCLUDE_PATTERN_NOT_FOUND.in(
                    "folder exclude remove: pattern '" + normalized + "' is not in folder '" + found.get().name()
                            + "'"));
            return 1;
        }
        registry.update(found.get().withExcludes(updated));
        System.out.println("Removed exclude '" + normalized + "' from folder '" + found.get().name() + "'.");
        return 0;
    }

    /** Whether every pattern can be used; prints the problem when one cannot. */
    static boolean tryCompile(List<String> patterns) {
        try {
            ExcludeMatcher.compile(patterns, CaseSensitivity.forCurrentOs());
            return true;
        } catch (RuntimeException e) {
            System.err.println(ErrorCode.EXCLUDE_PATTERN_INVALID.in(
                    "folder exclude: pattern rejected: " + e.getMessage()));
            return false;
        }
    }
}
