package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code check <path>}: says whether a file inside a registered folder would sync, which
 * exclude pattern decided that (the "winning" rule, per {@code .gitignore} last-match-wins
 * semantics), and the case mode used to match it.
 */
@Command(name = "check", description = "Shows whether a path syncs, the winning exclude rule and the case mode.")
public final class CheckCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Path to check, inside a registered folder.")
    Path path;

    @Override
    public Integer call() {
        Path absolute = path.toAbsolutePath().normalize();
        if (!Files.exists(absolute, LinkOption.NOFOLLOW_LINKS)) {
            System.err.println(ErrorCode.PATH_NOT_FOUND.in("check: " + path + " does not exist"));
            return 1;
        }

        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> owner = registry.findAll().stream()
                .filter(f -> absolute.startsWith(f.localPath()))
                .findFirst();
        if (owner.isEmpty()) {
            System.err.println(ErrorCode.PATH_NOT_IN_FOLDER.in(
                    "check: " + path + " is not inside any registered folder"));
            return 1;
        }
        FolderRecord folder = owner.get();

        String relativePath = folder.localPath().relativize(absolute).toString().replace('\\', '/');
        boolean isDirectory = Files.isDirectory(absolute, LinkOption.NOFOLLOW_LINKS);
        boolean isSymlink = Files.isSymbolicLink(absolute);
        CaseSensitivity caseSensitivity = CaseSensitivity.forCurrentOs();

        System.out.println("folder: " + folder.name());
        System.out.println("path: " + relativePath);

        // The folder's own marker file is never synced regardless of user excludes (design
        // doc: callers must treat it as always excluded), so it short-circuits before the
        // user's own patterns are even consulted.
        if (FolderMarkerFile.isMarkerPath(relativePath)) {
            System.out.println("syncs: no (excluded)");
            System.out.println("winning rule: " + FolderMarkerFile.FILE_NAME + " (folder marker file, always excluded)");
            System.out.println("case mode: " + caseSensitivity);
            return 0;
        }

        ExcludeMatcher matcher = ExcludeMatcher.compile(folder.excludes(), caseSensitivity);
        ExcludeMatcher.Decision decision = matcher.decide(relativePath, isDirectory, isSymlink);

        System.out.println(decision.excluded() ? "syncs: no (excluded)" : "syncs: yes");
        System.out.println("winning rule: " + (decision.winningPattern() == null ? "none" : decision.winningPattern()));
        System.out.println("case mode: " + caseSensitivity);
        return 0;
    }
}
