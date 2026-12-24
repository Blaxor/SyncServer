package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;

/** {@code folder delay <name> <seconds>}: sets how long a changed file must stay untouched before it is sent. */
@Command(name = "delay", description = "Sets the quiet time before a changed file is sent (default 5 seconds).")
public final class FolderDelayCommand implements Callable<Integer> {

    static final int LONGEST_SECONDS = 3600;

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Parameters(index = "1", description = "Seconds, 1 to " + LONGEST_SECONDS + ".")
    String seconds;

    @Override
    public Integer call() {
        long value;
        try {
            value = Long.parseLong(seconds.trim());
        } catch (NumberFormatException e) {
            value = 0;
        }
        if (value < 1 || value > LONGEST_SECONDS) {
            System.err.println(ErrorCode.BAD_OPTION.in(
                    "folder delay: the delay must be a whole number of seconds from 1 to " + LONGEST_SECONDS
                    + ", not '" + seconds + "'"));
            return 1;
        }
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> folder = FolderLookup.byName(registry, name);
        if (folder.isEmpty()) {
            System.err.println(ErrorCode.NO_SUCH_FOLDER.in("folder delay: no folder named '" + name + "'"));
            return 1;
        }
        registry.update(folder.get().withSendDelay(Duration.ofSeconds(value)));
        System.out.println("Folder '" + folder.get().name() + "' sends a changed file after " + value
                + " seconds without writes.");
        return 0;
    }
}
