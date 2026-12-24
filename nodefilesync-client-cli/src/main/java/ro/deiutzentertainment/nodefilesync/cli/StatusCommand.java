package ro.deiutzentertainment.nodefilesync.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import io.grpc.ManagedChannel;
import io.grpc.StatusRuntimeException;
import ro.deiutzentertainment.nodefilesync.cli.agent.ActivityLog;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.cli.agent.RunningAgent;
import ro.deiutzentertainment.nodefilesync.cli.agent.SyncAgent;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderLookup;
import ro.deiutzentertainment.nodefilesync.cli.folder.FolderRegistryLocator;
import ro.deiutzentertainment.nodefilesync.cli.sync.FolderRemovalState;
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
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TDeletionNotesRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDeletionNotesResponse;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TFolderNotesWaiting;
import ro.deiutzentertainment.nodefilesync.proto.TFolderRemoval;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.core.ProtocolVersion;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

/**
 * {@code status [name]}: a local scan of one registered folder (files, chunks, skipped links, refused
 * names with a rename hint), then this device's clock against the server when it is enrolled.
 */
@Command(name = "status", description = "Shows whether the agent runs, what it does per folder, recent errors and this"
        + " device's clock against the server; with a folder name also a local scan of that folder: files, chunks,"
        + " skipped links, refused names.")
public final class StatusCommand implements Callable<Integer> {

    private static final int RECENT_ERRORS = 5;

    @Parameters(index = "0", arity = "0..1", description = "Registered folder name; leave out for the server only.")
    String name;

    @Option(names = "--deleted", description = "Shows the deletion notes still waiting and the devices they wait for;"
            + " with a folder name, only that folder.")
    boolean deleted;

    @Override
    public Integer call() {
        if (deleted) {
            return reportDeleted();
        }
        reportAgent();
        int exit = name == null ? 0 : scanFolder();
        if (exit != 0) {
            return exit;
        }
        reportRemovals();
        return reportServer();
    }

    /**
     * Prints whether the agent runs here and, per folder, what it is doing: the state, files not ready, files
     * changing for long, downloads waiting for an open file and the reason the last sync failed; then the latest
     * errors from the activity log.
     */
    private void reportAgent() {
        Optional<SyncAgent> agent = RunningAgent.get();
        if (agent.isPresent()) {
            System.out.println("agent: running (process " + ProcessHandle.current().pid() + ")");
        } else {
            System.out.println("agent: not running");
        }
        Map<String, FolderStatus> states = new HashMap<>();
        agent.ifPresent(a -> a.status().forEach(st -> states.put(st.name(), st)));
        for (FolderRecord f : FolderRegistryLocator.open().findAll()) {
            if (name != null && !f.name().equalsIgnoreCase(name)) {
                continue;
            }
            FolderStatus st = states.get(f.name());
            if (st == null) {
                System.out.println("folder: " + f.name() + ": " + (f.enabled() ? "not synced now" : "paused"));
                continue;
            }
            System.out.println("folder: " + f.name() + ": " + st.state()
                    + (st.lastSync() == null ? "" : ", last sync " + st.lastSync()));
            st.notReady().forEach(p -> System.out.println("  not ready: " + p));
            st.changing().forEach(p -> System.out.println("  changing: " + p));
            st.waiting().forEach(p -> System.out.println("  waiting: " + p));
            if (!st.watching()) {
                System.out.println("  not watched: changes are found by the checks and the rescan");
            }
            if (!st.problem().isEmpty()) {
                System.out.println("  problem: " + st.problem());
            }
        }
        List<String> errors = ActivityLog.forState(ClientStateRoot.get()).recent(ActivityLog.ERROR, RECENT_ERRORS);
        if (!errors.isEmpty()) {
            System.out.println("recent errors:");
            errors.forEach(e -> System.out.println("  " + e));
        }
    }

    /** Lists the folders being removed from this device, and the files a partial removal kept. */
    private void reportRemovals() {
        for (FolderRecord f : FolderRegistryLocator.open().findAll()) {
            if (name != null && !f.name().equalsIgnoreCase(name)) {
                continue;
            }
            try {
                Optional<TFolderRemoval> removal = FolderRemovalState.read(ClientStateRoot.get(), f.id());
                if (removal.isEmpty()) {
                    continue;
                }
                if (!removal.get().getPartial()) {
                    System.out.println("removal: " + f.name() + ": being removed; run 'nodefilesync folder remove "
                            + f.name() + "' again to finish");
                    continue;
                }
                System.out.println("removal: " + f.name() + ": partial, " + removal.get().getKeptPathsCount()
                        + " kept files; run 'nodefilesync folder remove " + f.name() + "' again to finish");
                removal.get().getKeptPathsList().forEach(p -> System.out.println("  kept: " + p));
            } catch (IOException e) {
                System.err.println(ErrorCode.STATE_FILE_UNREADABLE.in(
                        "status: could not read the removal state of '" + f.name() + "': " + e.getMessage()));
            }
        }
    }

    /** Prints the clock offset against the server this device is enrolled with, and flags one beyond the limit. */
    private static int reportServer() {
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "status: could not read this device's enrollment: " + e.getMessage()));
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

    /** Prints, per share, the devices that have not applied some deletion notes yet and how many. */
    private int reportDeleted() {
        String onlyId = null;
        if (name != null) {
            Optional<FolderRecord> found = FolderLookup.byName(FolderRegistryLocator.open(), name);
            if (found.isEmpty()) {
                System.err.println(ErrorCode.NO_SUCH_FOLDER.in("status: no folder named '" + name + "'"));
                return 1;
            }
            onlyId = found.get().id();
        }
        Optional<TDeviceCredentials> credentials;
        try {
            credentials = SyncRunner.credentials();
        } catch (IOException e) {
            System.err.println(ErrorCode.ENROLLMENT_UNREADABLE.in(
                    "status: could not read this device's enrollment: " + e.getMessage()));
            return 1;
        }
        if (credentials.isEmpty()) {
            System.out.println("server: this device is not enrolled");
            return 0;
        }
        TDeviceCredentials c = credentials.get();
        ManagedChannel channel = SyncRunner.open(c);
        try {
            TRequestHeader header = TRequestHeader.newBuilder().setDeviceId(c.getDeviceId())
                    .setDeviceSecret(c.getDeviceSecret()).setDeviceTimeMillis(ClientClock.get().millis())
                    .setProtocolVersion(ProtocolVersion.CURRENT).build();
            TDeletionNotesResponse r = SyncServiceGrpc.newBlockingStub(channel).withDeadlineAfter(30, TimeUnit.SECONDS)
                    .listDeletionNotes(TDeletionNotesRequest.newBuilder().setHeader(header).build());
            int shown = 0;
            for (TFolderNotesWaiting f : r.getFoldersList()) {
                if (onlyId != null && !onlyId.equals(f.getFolderId())) {
                    continue;
                }
                shown++;
                System.out.println("share: " + f.getName());
                f.getDevicesList().forEach(d -> System.out.println("  waiting for " + d.getDeviceName() + ": "
                        + d.getNotes() + (d.getNotes() == 1 ? " deletion" : " deletions")));
            }
            if (shown == 0) {
                System.out.println("no deletion notes waiting");
            }
            return 0;
        } catch (StatusRuntimeException e) {
            System.err.println("status: " + SyncRunner.describe(e, c.getServerAddress()));
            return 1;
        } finally {
            SyncRunner.close(channel);
        }
    }

    private int scanFolder() {
        FolderRegistry registry = FolderRegistryLocator.open();
        Optional<FolderRecord> found = FolderLookup.byName(registry, name);
        if (found.isEmpty()) {
            System.err.println(ErrorCode.NO_SUCH_FOLDER.in("status: no folder named '" + name + "'"));
            return 1;
        }
        FolderRecord folder = found.get();

        ManifestBuilder builder = new ManifestBuilder(folder.localPath());
        TMetadata manifest;
        try {
            manifest = builder.build();
        } catch (UnreadableRootException e) {
            System.err.println(e.code().in("status: " + e.getMessage()));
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
