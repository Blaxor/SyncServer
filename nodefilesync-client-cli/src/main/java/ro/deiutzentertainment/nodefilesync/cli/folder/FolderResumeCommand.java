package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemovalState;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.Callable;

/** {@code folder resume <name>}: syncs a paused folder again; the agent catches up with a sync at once. */
@Command(name = "resume", description = "Syncs a paused folder again and catches up.")
public final class FolderResumeCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Override
    public Integer call() {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> folder = FolderLookup.byName(registry, name);
        if (folder.isEmpty()) {
            System.err.println(ErrorCode.NO_SUCH_FOLDER.in("folder resume: no folder named '" + name + "'"));
            return 1;
        }
        try {
            if (FolderRemovalState.read(ClientStateRoot.get(), folder.get().id()).isPresent()) {
                System.err.println(ErrorCode.FOLDER_BEING_REMOVED.in(
                        "folder resume: '" + folder.get().name() + "' is being removed from this device;"
                        + " run 'nodefilesync folder remove " + folder.get().name() + "' again to finish"));
                return 1;
            }
        } catch (IOException e) {
            System.err.println(ErrorCode.STATE_FILE_UNREADABLE.in(
                    "folder resume: could not read the folder's state: " + e.getMessage()));
            return 1;
        }
        if (folder.get().enabled()) {
            System.out.println("Folder '" + folder.get().name() + "' is not paused.");
            return 0;
        }
        registry.update(folder.get().withEnabled(true));
        System.out.println("Resumed folder '" + folder.get().name() + "'; run 'nodefilesync sync "
                + folder.get().name() + "' to catch up now, or the agent does it.");
        return 0;
    }
}
