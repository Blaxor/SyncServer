package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludePatternNormalizer;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderPathConflictException;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;

/**
 * {@code folder add <path> --name <name>}: shares a folder for the first time (CLI manual,
 * "folder" table). May contain files already.
 */
@Command(name = "add", description = "Shares a folder for the first time; may contain files.")
public final class FolderAddCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Local path of the folder to share.")
    Path path;

    @Option(names = "--name", required = true, description = "Display name for the folder, unique ignoring case.")
    String name;

    @Option(names = "--exclude", description = "Exclude pattern (gitignore style); repeatable.")
    List<String> excludes = new ArrayList<>();

    @Option(names = "--exclude-file", description = "File of exclude patterns, one per line.")
    Path excludeFile;

    @Override
    public Integer call() {
        if (name == null || name.isBlank()) {
            System.err.println("folder add: --name must not be blank");
            return 1;
        }
        if (name.length() > 63) {
            System.err.println("folder add: name must be at most 63 characters");
            return 1;
        }

        FolderRegistry registry = FolderRegistryLocator.open();
        for (FolderRecord existing : registry.findAll()) {
            if (existing.name().equalsIgnoreCase(name)) {
                System.err.println("folder add: a folder named '" + existing.name() + "' is already registered");
                return 1;
            }
        }

        List<String> normalizedExcludes = new ArrayList<>();
        for (String raw : excludes) {
            normalizedExcludes.add(ExcludePatternNormalizer.normalize(raw));
        }
        if (excludeFile != null) {
            try {
                for (String line : Files.readAllLines(excludeFile)) {
                    if (!line.isBlank()) {
                        normalizedExcludes.add(ExcludePatternNormalizer.normalize(line));
                    }
                }
            } catch (IOException e) {
                System.err.println("folder add: could not read --exclude-file " + excludeFile + ": " + e.getMessage());
                return 1;
            }
        }

        FolderRecord record = new FolderRecord(
                UUID.randomUUID().toString(),
                name,
                path,
                normalizedExcludes,
                true,
                FolderRecord.DEFAULT_SEND_DELAY);

        try {
            FolderRecord added = registry.add(record);
            System.out.println("Added folder '" + added.name() + "' at " + added.localPath() + " (id " + added.id() + ")");
            return 0;
        } catch (FolderPathConflictException e) {
            System.err.println("folder add: " + e.getMessage());
            return 1;
        } catch (UncheckedIOException e) {
            System.err.println("folder add: " + e.getCause().getMessage());
            return 1;
        }
    }
}
