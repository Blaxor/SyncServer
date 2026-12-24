package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderNameRules;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderPathConflictException;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;

/**
 * {@code folder add <path> --name <name>}: shares a folder for the first time (CLI manual,
 * "folder" table). May contain files already; on an enrolled device it is sent to the server right away.
 */
@Command(name = "add", description = "Shares a folder for the first time; may contain files.")
public final class FolderAddCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Local path of the folder to share.")
    Path path;

    @Option(names = "--name", required = true, description = "Name for the folder, unique ignoring case; may contain / to group it (project/in-sky).")
    String name;

    @Option(names = "--exclude", description = "Exclude pattern (gitignore style); repeatable.")
    List<String> excludes = new ArrayList<>();

    @Option(names = "--exclude-file", description = "File of exclude patterns, one per line.")
    Path excludeFile;

    /** Sends the new folder to the server when this device is enrolled; otherwise only says so. */
    private static int upload(FolderRecord added) {
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "folder add: could not read this device's enrollment: " + e.getMessage()));
            return 1;
        }
        if (credentials.isEmpty()) {
            System.out.println("This device is not enrolled yet; the folder is sent after 'nodefilesync enroll'"
                    + " and 'nodefilesync sync " + added.name() + "'");
            return 0;
        }
        return SyncRunner.run(credentials.get(), List.of(added), System.out, System.err);
    }

    @Override
    public Integer call() {
        if (name == null || name.isBlank()) {
            System.err.println(ErrorCode.SHARE_NAME_EMPTY.in("folder add: --name must not be blank"));
            return 1;
        }

        FolderRegistry registry = FolderRegistryLocator.open();
        List<String> existingNames = new ArrayList<>();
        for (FolderRecord existing : registry.findAll()) {
            if (existing.name().equalsIgnoreCase(name)) {
                System.err.println(ErrorCode.FOLDER_ALREADY_REGISTERED.in(
                        "folder add: a folder named '" + existing.name() + "' is already registered"));
                return 1;
            }
            existingNames.add(existing.name());
        }
        Refusal nameProblem = FolderNameRules.validate(name, existingNames);
        if (nameProblem != null) {
            System.err.println(nameProblem.code().in("folder add: " + nameProblem.reason()));
            return 1;
        }
        String folderName = FolderNameRules.normalize(name);

        List<String> normalizedExcludes;
        try {
            normalizedExcludes = FolderExcludeSupport.collect(excludes, excludeFile);
        } catch (IOException e) {
            System.err.println(ErrorCode.EXCLUDE_FILE_UNREADABLE.in(
                    "folder add: could not read --exclude-file " + excludeFile + ": " + e.getMessage()));
            return 1;
        }
        if (!FolderExcludeSupport.tryCompile(normalizedExcludes)) {
            return 1;
        }

        FolderRecord record = new FolderRecord(
                UUID.randomUUID().toString(),
                folderName,
                path,
                normalizedExcludes,
                true,
                FolderRecord.DEFAULT_SEND_DELAY);

        try {
            FolderRecord added = registry.add(record);
            System.out.println("Added folder '" + added.name() + "' at " + added.localPath() + " (id " + added.id() + ")");
            return upload(added);
        } catch (FolderPathConflictException e) {
            System.err.println(e.code().in("folder add: " + e.getMessage()));
            return 1;
        } catch (UncheckedIOException e) {
            System.err.println(ErrorCode.of(e, ErrorCode.LOCAL_FOLDER_NOT_WRITABLE).in(
                    "folder add: " + e.getMessage() + ": " + e.getCause().getMessage()));
            return 1;
        }
    }
}
