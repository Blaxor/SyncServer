package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.ParentCommand;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code folder exclude <name> list|add|remove}: manages this device's excludes for a folder
 * (CLI manual: "gitignore rules; `\` is stored as `/`"). The folder name comes before the
 * subcommand, per the manual's exact shape (not {@code folder exclude list <name>}), so it is a
 * positional parameter on this parent command and each subcommand reads it back via
 * {@code @ParentCommand}. Every change is round-tripped through {@link ExcludeMatcher#compile}
 * before being stored, so a pattern that cannot be compiled is rejected instead of silently
 * stored and ignored at sync time.
 */
@Command(name = "exclude", description = "Manages this device's excludes for a folder.",
        subcommands = {FolderExcludeCommand.ListSub.class, FolderExcludeCommand.AddSub.class, FolderExcludeCommand.RemoveSub.class})
public final class FolderExcludeCommand {

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Command(name = "list", description = "Lists this folder's exclude patterns.")
    public static final class ListSub implements Callable<Integer> {
        @ParentCommand
        FolderExcludeCommand parent;

        @Override
        public Integer call() {
            FolderRegistry registry = FolderRegistryLocator.open();
            Optional<FolderRecord> found = FolderLookup.byName(registry, parent.name);
            if (found.isEmpty()) {
                System.err.println(ErrorCode.NO_SUCH_FOLDER.in(
                        "folder exclude list: no folder named '" + parent.name + "'"));
                return 1;
            }
            List<String> patterns = found.get().excludes();
            if (patterns.isEmpty()) {
                System.out.println("No excludes.");
            } else {
                patterns.forEach(System.out::println);
            }
            return 0;
        }
    }

    @Command(name = "add", description = "Adds an exclude pattern.")
    public static final class AddSub implements Callable<Integer> {
        @ParentCommand
        FolderExcludeCommand parent;

        @Parameters(index = "0", description = "Exclude pattern (gitignore style).")
        String pattern;

        @Override
        public Integer call() {
            return FolderExcludeSupport.add(parent.name, pattern);
        }
    }

    @Command(name = "remove", description = "Removes an exclude pattern.")
    public static final class RemoveSub implements Callable<Integer> {
        @ParentCommand
        FolderExcludeCommand parent;

        @Parameters(index = "0", description = "Exclude pattern, exactly as stored (see 'exclude list').")
        String pattern;

        @Override
        public Integer call() {
            return FolderExcludeSupport.remove(parent.name, pattern);
        }
    }
}
