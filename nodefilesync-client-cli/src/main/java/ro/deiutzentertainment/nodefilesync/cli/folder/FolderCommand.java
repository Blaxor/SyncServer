package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;

/**
 * {@code folder}: the shared-folder command group. Holds {@code add}, {@code join},
 * {@code list}, {@code exclude}, {@code remove}. {@code pause}/{@code resume}/{@code delay}
 * are not implemented here: some need the network/sync layer, others are simply out of
 * scope for this module so far.
 */
@Command(name = "folder",
        description = "Manages shared folders on this device.",
        subcommands = {
                FolderAddCommand.class,
                FolderJoinCommand.class,
                FolderListCommand.class,
                FolderExcludeCommand.class,
                FolderRemoveCommand.class
        })
public final class FolderCommand {
}
