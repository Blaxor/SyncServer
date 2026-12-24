package ro.deiutzentertainment.nodefilesync.cli.folder;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemove;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderSync;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code folder remove <name>}: this device leaves a shared folder and deletes its copy, or only leaves
 * when the folder or its marker is missing or wrong, or when the files are to be kept.
 */
@Command(name = "remove", description = "Leaves a shared folder on this device; deletes its copy unless --keep-files.")
public final class FolderRemoveCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Option(names = "--keep-files", description = "Keep all files; only stop syncing.")
    boolean keepFiles;

    @Option(names = "--yes", description = "Do not ask first.")
    boolean yes;

    @Option(names = "--force", description = "Work with the server unreachable; skips the checks that all changes"
            + " are sent and the server holds every file, and may lose unsent changes.")
    boolean force;

    /** True when the command was told not to ask first. */
    public boolean assumesYes() {
        return yes;
    }

    @Override
    public Integer call() {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> folder = FolderLookup.byName(registry, name);
        if (folder.isEmpty()) {
            System.err.println(ErrorCode.NO_SUCH_FOLDER.in("folder remove: no folder named '" + name + "'"));
            return 1;
        }
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "folder remove: could not read this device's enrollment: " + e.getMessage()));
            return 1;
        }
        if (credentials.isEmpty()) {
            System.err.println(ErrorCode.NOT_ENROLLED.in(
                    "folder remove: this device is not enrolled; run 'nodefilesync enroll' first"));
            return 1;
        }
        ManagedChannel channel = SyncRunner.open(credentials.get());
        try {
            FolderSync sync = new FolderSync(channel, credentials.get(), ClientStateRoot.get());
            FolderRemove remove = new FolderRemove(sync, registry, ClientStateRoot.get(), System.out, System.err);
            BufferedReader keyboard = new BufferedReader(new InputStreamReader(System.in));
            return remove.run(folder.get(), new FolderRemove.Options(keepFiles, force, yes), question -> {
                System.out.print(question + " [y/N] ");
                System.out.flush();
                String line = keyboard.readLine();
                return line != null && (line.trim().equalsIgnoreCase("y") || line.trim().equalsIgnoreCase("yes"));
            });
        } catch (StatusRuntimeException e) {
            System.err.println("folder remove: " + SyncRunner.describe(e, credentials.get().getServerAddress()));
        } catch (IOException | RuntimeException e) {
            System.err.println(ErrorCode.of(e, ErrorCode.COMMAND_FAILED).in(
                    "folder remove: failed: " + e.getMessage()));
        } finally {
            SyncRunner.close(channel);
        }
        return 1;
    }
}
