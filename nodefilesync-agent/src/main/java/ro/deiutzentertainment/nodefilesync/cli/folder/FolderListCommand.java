package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.Callable;

/**
 * {@code folder list} / {@code folder list --available}: folders on this device, or folders
 * visible on the server (CLI manual, "folder" table). {@code --available} needs the network/
 * enrollment layer (D2+), not built yet, so it is refused here rather than silently ignored.
 */
@Command(name = "list", description = "Folders here, or folders you can see on the server.")
public final class FolderListCommand implements Callable<Integer> {

    @Option(names = "--available", description = "Folders you can see on the server (not yet available in this build).")
    boolean available;

    @Override
    public Integer call() {
        if (available) {
            System.err.println("folder list --available: needs enrollment with a server, not built yet (D2)");
            return 1;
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
                    + "\t" + (f.enabled() ? "enabled" : "paused")
                    + "\texcludes=" + f.excludes().size()
                    + "\tdelay=" + f.sendDelay().toSeconds() + "s"
                    + "\tid=" + f.id());
        }
        return 0;
    }
}
