package ro.deiutzentertainment.nodefilesync.cli.folder;

import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemovalState;
import ro.deiutzentertainment.nodefilesync.cli.sync.ServerShares;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TFolderRemoval;

import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code folder list} / {@code folder list --available}: folders on this device, or folders
 * visible on the server (CLI manual, "folder" table).
 */
@Command(name = "list", description = "Folders here, or folders you can see on the server.")
public final class FolderListCommand implements Callable<Integer> {

    @Option(names = "--available", description = "Folders you can see on the server (grouped, with size).")
    boolean available;

    /** Prints the server's shares grouped by their upper name parts, with sizes. */
    private static int listAvailable() {
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "folder list: could not read this device's enrollment: " + e.getMessage()));
            return 1;
        }
        if (credentials.isEmpty()) {
            System.err.println(ErrorCode.NOT_ENROLLED.in(
                    "folder list: this device is not enrolled; run 'nodefilesync enroll' first"));
            return 1;
        }
        ManagedChannel channel = SyncRunner.open(credentials.get());
        try {
            List<AvailableShares.Share> shares = ServerShares.list(channel, credentials.get()).shares().stream()
                    .map(s -> new AvailableShares.Share(s.name(), s.size())).toList();
            if (shares.isEmpty()) {
                System.out.println("The server shares no folders yet.");
                return 0;
            }
            AvailableShares.format(shares).forEach(System.out::println);
            return 0;
        } catch (StatusRuntimeException e) {
            System.err.println("folder list: " + SyncRunner.describe(e, credentials.get().getServerAddress()));
            return 1;
        } finally {
            SyncRunner.close(channel);
        }
    }

    /** enabled, paused, or removing / partial while the folder is being removed from this device. */
    private static String state(FolderRecord f) {
        try {
            Optional<TFolderRemoval> removal = FolderRemovalState.read(ClientStateRoot.get(), f.id());
            if (removal.isPresent()) {
                return removal.get().getPartial() ? "partial" : "removing";
            }
        } catch (IOException e) {
            // listed by its stored state below
        }
        return f.enabled() ? "enabled" : "paused";
    }

    @Override
    public Integer call() {
        if (available) {
            return listAvailable();
        }

        FolderRegistry registry = FolderRegistryLocator.open();
        List<FolderRecord> folders = registry.findAll();
        folders.sort(Comparator.comparing(FolderRecord::name, String.CASE_INSENSITIVE_ORDER));

        if (folders.isEmpty()) {
            System.out.println("No folders registered.");
            return 0;
        }
        for (FolderRecord f : folders) {
            System.out.println(f.name()
                    + "\t" + f.localPath()
                    + "\t" + state(f)
                    + "\texcludes=" + f.excludes().size()
                    + "\tdelay=" + f.sendDelay().toSeconds() + "s"
                    + "\tid=" + f.id());
        }
        return 0;
    }
}
