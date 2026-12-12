package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.Parameters;
import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderLookup;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.cli.sync.ServerShares;
import ro.deiutzentertainment.nodefilesync.cli.sync.SyncRunner;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkIndex;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.device.ClockOffset;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.core.manifest.UnreadableRootException;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;

/**
 * {@code status [name]}: a local scan of one registered folder (files, chunks, skipped links, refused
 * names with a rename hint), then this device's clock against the server when it is enrolled.
 */
@Command(name = "status", description = "Shows this device's clock against the server and, with a folder name, a local scan"
        + " of that folder: files, chunks, skipped links, refused names.")
public final class StatusCommand implements Callable<Integer> {

    @Parameters(index = "0", arity = "0..1", description = "Registered folder name; leave out for the server only.")
    String name;

    @Override
    public Integer call() {
        int exit = name == null ? 0 : scanFolder();
        if (exit != 0) {
            return exit;
        }
        return reportServer();
    }

    /** Prints the clock offset against the server this device is enrolled with, and flags one beyond the limit. */
    private static int reportServer() {
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println("status: could not read this device's enrollment: " + e.getMessage());
            return 1;
        }
        if (credentials.isEmpty()) {
            System.out.println("server: this device is not enrolled");
            return 0;
        }
        ManagedChannel channel = SyncRunner.open(credentials.get());
        try {
            ServerShares.Listing listing = ServerShares.list(channel, credentials.get());
            System.out.println("server: " + credentials.get().getServerAddress());
            System.out.println("clock: " + ClockOffset.describe(listing.clockOffsetMillis()));
            if (ClockOffset.isWrong(listing.clockOffsetMillis(), listing.clockWarningMillis())) {
                System.out.println("warning: this device's clock is more than " + listing.clockWarningMillis() / 60_000
                        + " minutes off the server's; set the clock right so the newest change wins");
            }
            return 0;
        } catch (StatusRuntimeException e) {
            System.err.println("status: " + SyncRunner.describe(e, credentials.get().getServerAddress()));
            return 1;
        } finally {
            SyncRunner.close(channel);
        }
    }

    private int scanFolder() {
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
