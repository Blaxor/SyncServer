package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;

/**
 * {@code folder}: the shared-folder command group. Holds {@code add}, {@code join},
 * {@code list}, {@code exclude}, {@code delay}, {@code pause}, {@code resume} and {@code remove}.
 */
@Command(name = "folder",
        description = "Manages shared folders on this device.",
        subcommands = {
                FolderAddCommand.class,
                FolderJoinCommand.class,
                FolderListCommand.class,
                FolderExcludeCommand.class,
                FolderDelayCommand.class,
                FolderPauseCommand.class,
                FolderResumeCommand.class,
                FolderRemoveCommand.class
        })
public final class FolderCommand {
}
