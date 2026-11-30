package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;

/**
 * {@code folder}: the shared-folder command group. Holds exactly the subset NFILESYNC-26 asks
 * for -- {@code add}, {@code list}, {@code exclude} -- nothing beyond the ticket's scope
 * (no {@code remove}/{@code pause}/{@code resume}/{@code join}/{@code delay}; those need the
 * network/sync layer or were never asked for here).
 */
@Command(name = "folder",
        description = "Manages shared folders on this device.",
        subcommands = {
                FolderAddCommand.class,
                FolderListCommand.class,
                FolderExcludeCommand.class
        })
public final class FolderCommand {
}
