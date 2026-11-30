package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;

/**
 * {@code folder}: the shared-folder command group (CLI manual, "folder" table). Holds the local
 * subset wired up by NFILESYNC-26 (add/list/exclude/remove/pause/resume); {@code join} and
 * {@code delay} need the network/sync layer and are not part of this task.
 */
@Command(name = "folder",
        description = "Manages shared folders on this device.",
        subcommands = {
                FolderAddCommand.class,
                FolderListCommand.class,
                FolderExcludeCommand.class,
                FolderRemoveCommand.class,
                FolderPauseCommand.class,
                FolderResumeCommand.class
        })
public final class FolderCommand {
}
