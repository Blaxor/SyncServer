package ro.deiutzentertainment.nodefilesync.cli.sync;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.agent.ActivityLog;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderLookup;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

/** {@code sync [name]}: sends one folder, or every enabled folder, to the server now. */
@Command(name = "sync", description = "Sends a folder's changes to the server now; with no name, every enabled folder.")
public final class SyncCommand implements Callable<Integer> {

    @Parameters(index = "0", arity = "0..1", description = "Name of the folder to sync.")
    String name;

    @Override
    public Integer call() {
        FolderRegistry registry = FolderRegistryLocator.open();
        List<FolderRecord> folders;
        if (name != null) {
            Optional<FolderRecord> folder = FolderLookup.byName(registry, name);
            if (folder.isEmpty()) {
                System.err.println(ErrorCode.NO_SUCH_FOLDER.in(
                        "sync: no folder named '" + name + "'; see 'nodefilesync folder list'"));
                return 1;
            }
            folders = List.of(folder.get());
        } else {
            folders = registry.findAll().stream().filter(FolderRecord::enabled).toList();
            if (folders.isEmpty()) {
                System.out.println("sync: no folders to sync; add one with 'nodefilesync folder add'");
                return 0;
            }
        }

        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "sync: could not read this device's enrollment: " + e.getMessage()));
            return 1;
        }
        if (credentials.isEmpty()) {
            System.err.println(ErrorCode.NOT_ENROLLED.in(
                    "sync: this device is not enrolled; run 'nodefilesync enroll' first"));
            return 1;
        }
        ActivityLog log = ActivityLog.forState(ClientStateRoot.get());
        return SyncRunner.run(credentials.get(), folders, log.tee(System.out, ActivityLog.INFO),
                log.tee(System.err, ActivityLog.ERROR));
    }
}
