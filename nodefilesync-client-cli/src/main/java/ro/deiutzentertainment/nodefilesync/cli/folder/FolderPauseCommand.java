package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.Optional;
import java.util.concurrent.Callable;

/** {@code folder pause <name>}: stops syncing a folder for now; its files and state stay as they are. */
@Command(name = "pause", description = "Stops syncing a folder for now.")
public final class FolderPauseCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Override
    public Integer call() {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> folder = FolderLookup.byName(registry, name);
        if (folder.isEmpty()) {
            System.err.println(ErrorCode.NO_SUCH_FOLDER.in("folder pause: no folder named '" + name + "'"));
            return 1;
        }
        if (!folder.get().enabled()) {
            System.out.println("Folder '" + folder.get().name() + "' is already paused.");
            return 0;
        }
        registry.update(folder.get().withEnabled(false));
        System.out.println("Paused folder '" + folder.get().name() + "'; 'nodefilesync folder resume "
                + folder.get().name() + "' catches up.");
        return 0;
    }
}
