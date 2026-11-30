package ro.deiutzentertainment.nodefilesync.cli.folder;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code folder remove <name>}.
 *
 * <p><b>Scope note (NFILESYNC-26):</b> the CLI manual describes a full {@code folder remove} that
 * deletes the local copy (file by file, with "all changes sent" / "server has every file" safety
 * checks, {@code --keep-files}, {@code --force}, etc.) — that behaviour belongs to D4
 * (deletions, NFILESYNC-33..36), which has not landed. D1/NFILESYNC-26 only wires the local
 * {@link FolderRegistry}, so this is deliberately the HANDOFF known-gap "no `folder remove` before
 * D4" resolved as a local-only deregister: it removes the folder from this device's registry and
 * does not touch the folder's contents or its marker file (so a stray marker is harmless and the
 * path can be re-added later; nothing about sync state propagation is attempted). {@code --yes}
 * and {@code --force} are accepted for CLI-manual flag compatibility but currently have no effect,
 * since no deletion or network check happens to skip.
 */
@Command(name = "remove", description = "Deregisters a folder on this device (local-only; see class javadoc for the D4 gap).")
public final class FolderRemoveCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Folder name.")
    String name;

    @Option(names = "--keep-files", description = "Accepted for CLI-manual compatibility; no files are ever touched by this local-only deregister.")
    boolean keepFiles;

    @Option(names = "--yes", description = "Accepted for CLI-manual compatibility; this command never prompts.")
    boolean yes;

    @Option(names = "--force", description = "Accepted for CLI-manual compatibility; no server/network checks are performed to skip.")
    boolean force;

    @Override
    public Integer call() {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> found = FolderLookup.byName(registry, name);
        if (found.isEmpty()) {
            System.err.println("folder remove: no folder named '" + name + "'");
            return 1;
        }
        registry.remove(found.get().id());
        System.out.println("Removed folder '" + found.get().name() + "' from this device's registry. "
                + "Its files and marker file were left untouched (local-only deregister; see 'folder remove --help').");
        return 0;
    }
}
