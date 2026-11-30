package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;

/**
 * {@code folder}: the shared-folder command group. Holds {@code add}, {@code list},
 * {@code exclude} ({@code remove}/{@code pause}/{@code resume}/{@code join}/{@code delay}
 * need the network/sync layer and are not implemented here).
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
