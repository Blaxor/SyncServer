package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderLookup;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkIndex;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.core.manifest.UnreadableRootException;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code status <name>}: a local-only scan of one registered folder, without a network --
 * files, chunks, skipped links and refused names with a rename hint (NFILESYNC-26 scope).
 */
@Command(name = "status", description = "Shows a local scan of a folder: files, chunks, skipped links, refused names.")
public final class StatusCommand implements Callable<Integer> {

    @Parameters(index = "0", description = "Registered folder name.")
    String name;

    @Override
    public Integer call() {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> found = FolderLookup.byName(registry, name);
        if (found.isEmpty()) {
            System.err.println("status: no folder named '" + name + "'");
            return 1;
        }
        FolderRecord folder = found.get();

        ManifestBuilder builder = new ManifestBuilder(folder.localPath());
        TMetadata manifest;
        try {
            manifest = builder.build();
        } catch (UnreadableRootException e) {
            System.err.println("status: " + e.getMessage());
            return 1;
        }

        // The folder's own marker file (design doc: "never synced"; callers must treat it as
        // always excluded) is scanned like any other file but must not be counted here.
        TMetadata.Builder withoutMarker = manifest.toBuilder().clearFiles();
        manifest.getFilesList().stream()
                .filter(f -> !(f.getFolderPath().isEmpty() && FolderMarkerFile.isMarkerPath(f.getNameWithExtension())))
                .forEach(withoutMarker::addFiles);
        TMetadata countedManifest = withoutMarker.build();

        long fileCount = countedManifest.getFilesList().stream()
                .filter(f -> f.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE)
                .count();
        int chunkCount = ChunkIndex.build(countedManifest, ChunkerVersion.current()).size();
        List<String> skippedLinks = builder.skippedLinks();
        List<RefusedEntry> refused = builder.refusedEntries();

        System.out.println("folder: " + folder.name());
        System.out.println("files: " + fileCount);
        System.out.println("chunks: " + chunkCount);
        System.out.println("skipped links: " + skippedLinks.size());
        for (String link : skippedLinks) {
            System.out.println("  " + link);
        }
        System.out.println("refused: " + refused.size());
        for (RefusedEntry entry : refused) {
            System.out.println("  " + entry.relativePath() + ": " + entry.reason());
        }
        return 0;
    }
}
