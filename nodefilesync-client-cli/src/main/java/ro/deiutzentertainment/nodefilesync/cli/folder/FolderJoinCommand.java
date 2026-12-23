package ro.deiutzentertainment.nodefilesync.cli.folder;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderJoin;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderSync;
import ro.deiutzentertainment.nodefilesync.cli.sync.ServerShares;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderNameRules;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code folder join <name> <path>}: joins a folder the server shares into an empty (or new) local
 * folder and downloads it.
 */
@Command(name = "join", description = "Joins a shared folder into an empty folder on this device.")
public final class FolderJoinCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Name of the shared folder, as 'folder list --available' shows it.")
    String name;

    @Parameters(index = "1", description = "Local folder to fill; it must be empty or not exist yet.")
    Path path;

    @Option(names = "--exclude", description = "Exclude pattern (gitignore style); repeatable.")
    List<String> excludes = new ArrayList<>();

    @Option(names = "--exclude-file", description = "File of exclude patterns, one per line.")
    Path excludeFile;

    @Override
    public Integer call() {
        List<String> normalizedExcludes;
        try {
            normalizedExcludes = FolderExcludeSupport.collect(excludes, excludeFile);
        } catch (IOException e) {
            System.err.println(ErrorCode.EXCLUDE_FILE_UNREADABLE.in(
                    "folder join: could not read --exclude-file " + excludeFile + ": " + e.getMessage()));
            return 1;
        }
        if (!FolderExcludeSupport.tryCompile(normalizedExcludes)) {
            return 1;
        }
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "folder join: could not read this device's enrollment: " + e.getMessage()));
            return 1;
        }
        if (credentials.isEmpty()) {
            System.err.println(ErrorCode.NOT_ENROLLED.in(
                    "folder join: this device is not enrolled; run 'nodefilesync enroll' first"));
            return 1;
        }

        FolderRegistry registry = FolderRegistryLocator.open();
        ManagedChannel channel = SyncRunner.open(credentials.get());
        try {
            Optional<ServerShares.Share> share = ServerShares.list(channel, credentials.get()).shares().stream()
                    .filter(s -> s.name().equalsIgnoreCase(name)).findFirst();
            if (share.isEmpty()) {
                System.err.println(ErrorCode.SHARE_NOT_FOUND.in(
                        "folder join: the server has no shared folder named '" + name
                        + "'; see 'nodefilesync folder list --available'"));
                return 1;
            }
            List<String> existingNames = registry.findAll().stream().map(FolderRecord::name).toList();
            if (FolderLookup.byName(registry, share.get().name()).isPresent()) {
                System.err.println(ErrorCode.FOLDER_ALREADY_REGISTERED.in(
                        "folder join: this device already has a folder named '" + share.get().name() + "'"));
                return 1;
            }
            Refusal nameProblem = FolderNameRules.validate(share.get().name(), existingNames);
            if (nameProblem != null) {
                System.err.println(nameProblem.code().in("folder join: " + nameProblem.reason()));
                return 1;
            }
            FolderSync sync = new FolderSync(channel, credentials.get(), ClientStateRoot.get());
            int[] lastTenth = {-1};
            String shown = share.get().name();
            FolderSync.Outcome o = new FolderJoin(sync, registry).join(share.get().id(), shown, path,
                    normalizedExcludes, (done, total) -> {
                        int tenth = total == 0 ? 10 : (int) (done * 10 / total);
                        if (tenth != lastTenth[0]) {
                            lastTenth[0] = tenth;
                            System.out.println(shown + ": " + tenth * 10 + "% (" + SyncRunner.size(done) + " of "
                                    + SyncRunner.size(total) + ")");
                        }
                    });
            System.out.println("Joined folder '" + shown + "' at " + path.toAbsolutePath().normalize()
                    + ": received " + o.entriesReceived() + " entries, server version " + o.version());
            if (o.pausedForSpace()) {
                System.out.println(ErrorCode.DEVICE_DISK_FULL.in(
                        shown + ": paused: not enough free space to download; free space, then run"
                        + " 'nodefilesync folder join' again"));
            }
            return 0;
        } catch (FolderSync.SyncException e) {
            System.err.println(e.code().in("folder join: " + e.getMessage()));
        } catch (StatusRuntimeException e) {
            System.err.println("folder join: " + SyncRunner.describe(e, credentials.get().getServerAddress()));
        } catch (IOException | RuntimeException e) {
            System.err.println(ErrorCode.of(e, ErrorCode.COMMAND_FAILED).in("folder join: failed: " + e.getMessage()));
        } finally {
            SyncRunner.close(channel);
        }
        return 1;
    }
}
