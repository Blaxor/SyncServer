package ro.deiutzentertainment.nodefilesync.cli.sync;

import com.google.protobuf.ByteString;
import io.grpc.Channel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import ro.deiutzentertainment.nodefilesync.core.error.CodedError;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.cli.ClientClock;
import ro.deiutzentertainment.nodefilesync.cli.RequestHeaders;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerSources;
import ro.deiutzentertainment.nodefilesync.core.ShareStopped;
import ro.deiutzentertainment.nodefilesync.core.apply.AssembledFileHashMismatchException;
import ro.deiutzentertainment.nodefilesync.core.apply.ChunkHashMismatchException;
import ro.deiutzentertainment.nodefilesync.core.apply.FileAssembler;
import ro.deiutzentertainment.nodefilesync.core.apply.FileStillOpenException;
import ro.deiutzentertainment.nodefilesync.core.apply.IncomingChunk;
import ro.deiutzentertainment.nodefilesync.core.apply.InsufficientDiskSpaceException;
import ro.deiutzentertainment.nodefilesync.core.apply.PreviousFileState;
import ro.deiutzentertainment.nodefilesync.core.apply.TargetChangedSinceScanException;
import ro.deiutzentertainment.nodefilesync.core.apply.UnsafeRelativePathException;
import ro.deiutzentertainment.nodefilesync.core.chunk.Chunk;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.datastorage.LockTimeoutException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.device.ClockOffset;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.manifest.DeletedVersion;
import ro.deiutzentertainment.nodefilesync.core.manifest.HashMemory;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.core.manifest.UnreadableRootException;
import ro.deiutzentertainment.nodefilesync.core.name.WindowsNameValidator;
import ro.deiutzentertainment.nodefilesync.core.peer.ChunkSource;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;
import ro.deiutzentertainment.nodefilesync.core.sync.ChangeDetector;
import ro.deiutzentertainment.nodefilesync.core.sync.FileSnapshot;
import ro.deiutzentertainment.nodefilesync.core.sync.SyncAction;
import ro.deiutzentertainment.nodefilesync.core.transfer.TransitCodec;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TCreateFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;
import ro.deiutzentertainment.nodefilesync.proto.TDownloadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TDownloadChunkResponse;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TLeaveFolderRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestResponse;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TPushRequest;
import ro.deiutzentertainment.nodefilesync.proto.TPushResponse;
import ro.deiutzentertainment.nodefilesync.proto.TQueryMissingChunksRequest;
import ro.deiutzentertainment.nodefilesync.proto.TRefusedPath;
import ro.deiutzentertainment.nodefilesync.proto.TRequestHeader;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkRequest;
import ro.deiutzentertainment.nodefilesync.proto.TUploadChunkResponse;
import ro.deiutzentertainment.nodefilesync.proto.TWaitingReplace;
import ro.deiutzentertainment.nodefilesync.proto.TWaitingReplaces;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;

/**
 * Syncs one folder both ways with the server. It scans the folder, reads the server's manifest and
 * decides per entry: an entry only one side changed goes to the other side; when both changed a file,
 * the newer one wins, with times corrected by the device's clock offset. Downloads are assembled in
 * temporary space and swapped in; uploads send only the chunks the server lacks. When another device
 * pushed in between, the sync starts over from the new server manifest. A file or folder that was synced and
 * is now gone from this device is sent as a deletion once no further deletion has appeared for the hold time;
 * it removes only the version this device had synced. A deletion recorded by another device removes the local
 * file only when it is still that version. A path that changed between file, folder and link is sent as a
 * delete and a create, or replaced here, when only one side changed it; a name changed only in letter case
 * replaces the old name on both sides.
 */
public final class FolderSync {

    /** The file in a folder's client state that holds the entries both sides last agreed on. */
    public static final String LAST_SENT_FILE = "last-sent.pb";

    /** The file in a folder's client state that lists the downloads waiting to replace an open file. */
    public static final String WAITING_FILE = "waiting.pb";

    /** The hidden temporary folder inside a synced folder, used when the state folder is on another disk. */
    public static final String IN_FOLDER_TEMP = FolderMarkerFile.IN_FOLDER_TEMP;

    private static final long CALL_SECONDS = 60;
    private static final int MAX_PUSH_ATTEMPTS = 5;
    /** Files are downloaded in groups of about this size, so that finished files appear while others are still coming. */
    private static final long DOWNLOAD_GROUP_BYTES = 256L * 1024 * 1024;
    private static final String SERVER_NAME = "the server";
    private static final String KEPT_EXCLUDED = "kept, excluded content";

    /** How long deletions are held, with no further deletion, before they are sent. */
    public static final Duration DELETION_HOLD = AgentSettings.DEFAULT_DELETION_HOLD;

    /** Told how many bytes of the chunks to download, then of those to upload, have been transferred so far. */
    public interface Progress {
        void transferred(long doneBytes, long totalBytes);

        /** Told that the given number of deletions are held back for the given time before they are sent. */
        default void holding(int deletions, Duration hold) {
        }

        /** Told that this sync just created, replaced or removed the entry at this path inside the folder. */
        default void wrote(String relativePath) {
        }

        /**
         * Told that the entry at this path is deleted: removed here because another device deleted it
         * ({@code byDevice} is that device's name), or sent as deleted by this device ({@code byDevice} is empty).
         */
        default void deleted(String relativePath, String byDevice) {
        }

        /** Told how much data of downloads that will not go on this sync removed. */
        default void removedLeftovers(int files, long bytes) {
        }
    }

    /** Waits for the given time. */
    public interface Pause {
        void sleep(Duration time) throws InterruptedException;
    }

    /** The usable bytes on the disk holding a path. */
    interface DiskSpace {
        long usableBytes(Path path) throws IOException;
    }

    /**
     * What a sync did, for the command to report.
     *
     * @param notTaken  server entries this device did not take, and why
     * @param notReady  local files that were locked or kept changing; they are tried again next time
     * @param waiting   downloaded files waiting to replace a local file that is open
     * @param deletionsSent    entries sent as deleted
     * @param deletionsStopped why no deletions were sent or applied, or empty
     * @param deletionsApplied entries removed here because another device deleted them
     * @param kept      folders kept because they hold only excluded content
     * @param skippedDevices other devices no longer asked for chunks because they could not be reached or kept failing
     */
    public record Outcome(long version, int entriesSent, long bytesUploaded, List<RefusedEntry> refusedHere,
                          List<RefusedEntry> refusedByServer, boolean serverCopyIncomplete, int entriesReceived,
                          List<RefusedEntry> notTaken, List<String> notReady, List<String> waiting,
                          boolean pausedForSpace, long clockOffsetMillis, long clockWarningMillis, int deletionsSent,
                          String deletionsStopped, int deletionsApplied, List<RefusedEntry> kept,
                          List<String> skippedDevices) {

        /** True when this device's clock is further off the server's than the server allows. */
        public boolean clockWarning() {
            return ClockOffset.isWrong(clockOffsetMillis, clockWarningMillis);
        }
    }

    /** A sync that could not finish; the message is meant for the person running it. */
    public static class SyncException extends Exception implements CodedError {

        private final ErrorCode code;

        public SyncException(ErrorCode code, String message) {
            super(message);
            this.code = code;
        }

        @Override
        public ErrorCode code() {
            return code;
        }
    }

    /** The server ended the share; this device keeps its files and stops syncing the folder. */
    public static final class ShareEndedException extends SyncException {
        public ShareEndedException(String folderName) {
            super(ErrorCode.SHARE_ENDED, "the server ended the share '" + folderName
                    + "' for every device; this device stops syncing it and keeps its files");
        }
    }

    private record FileRange(Path file, long offset, int length) {
    }

    /** What happened to one download. */
    private enum Placed { DONE, WAITING, TARGET_CHANGED, NO_SPACE, SKIPPED }

    /** Counts kept over the attempts of one sync. */
    private static final class Tally {
        final Progress progress;
        /** The chunks this device can give to other devices. */
        final HeldChunks chunks;
        int sent;
        long uploaded;
        int received;
        int deleted;
        int applied;
        boolean holding;
        Set<String> held = Set.of();
        final Map<String, RefusedEntry> kept = new LinkedHashMap<>();
        /** The device that deleted each entry this sync is removing, by path. */
        final Map<String, String> deletedBy = new HashMap<>();
        /** The server's names of the devices that deleted entries, by device id. */
        final Map<String, String> deviceNames = new HashMap<>();

        /** The device's name, or its id when the server gave none; empty stays empty. */
        String deviceName(String deviceId) {
            return deviceNames.getOrDefault(deviceId, deviceId);
        }
        String deletionsStopped = "";
        boolean pausedForSpace;
        boolean serverCopyIncomplete;
        final Map<String, RefusedEntry> notTaken = new LinkedHashMap<>();
        final Set<String> notReady = new LinkedHashSet<>();
        final Set<String> skippedDevices = new LinkedHashSet<>();
        /** Files whose download goes on in a later sync; their downloaded chunks are kept. */
        final Set<String> unfinished = new HashSet<>();
        /** The files of downloads that will not go on, removed by this sync. */
        int leftoverFiles;
        long leftoverBytes;
        /** Where this sync pass finds each synced path on disk. */
        DiskNames names;

        Tally(Progress progress, HeldChunks chunks) {
            this.progress = progress;
            this.chunks = chunks;
        }

        void wrote(String path) {
            progress.wrote(path);
        }
    }

    private final Channel channel;
    private final SyncServiceGrpc.SyncServiceBlockingStub stub;
    private final SyncServiceGrpc.SyncServiceStub async;
    private final TDeviceCredentials credentials;
    private final StateDirectory state;
    private final Clock clock;
    private final DiskSpace disk;
    private final Duration deletionHold;
    private final Pause pause;
    private final FileAssembler assembler = new FileAssembler();
    private final ChangeDetector detector = new ChangeDetector();
    private final HashMemory hashes = new HashMemory();
    private final Map<String, Long> syncedVersions = new ConcurrentHashMap<>();

    public FolderSync(Channel channel, TDeviceCredentials credentials, Path stateRoot) {
        this(channel, credentials, stateRoot, ClientClock.get(), p -> Files.getFileStore(p).getUsableSpace(),
                DELETION_HOLD, time -> Thread.sleep(time));
    }

    /** A sync that sends deletions at once. */
    FolderSync(Channel channel, TDeviceCredentials credentials, Path stateRoot, Clock clock, DiskSpace disk) {
        this(channel, credentials, stateRoot, clock, disk, Duration.ZERO, time -> { });
    }

    /** A sync that holds deletions for the given time, waiting with the given pause. */
    public FolderSync(Channel channel, TDeviceCredentials credentials, Path stateRoot, Duration deletionHold,
                      Pause pause) {
        this(channel, credentials, stateRoot, ClientClock.get(), p -> Files.getFileStore(p).getUsableSpace(),
                deletionHold, pause);
    }

    FolderSync(Channel channel, TDeviceCredentials credentials, Path stateRoot, Clock clock, DiskSpace disk,
               Duration deletionHold, Pause pause) {
        this.deletionHold = deletionHold;
        this.pause = pause;
        this.channel = channel;
        this.stub = SyncServiceGrpc.newBlockingStub(channel);
        this.async = SyncServiceGrpc.newStub(channel);
        this.credentials = credentials;
        this.state = new StateDirectory(stateRoot);
        this.clock = clock;
        this.disk = disk;
    }

    /** Syncs without giving chunks to other devices. */
    public Outcome sync(FolderRecord folder, Progress progress) throws SyncException, IOException {
        return sync(folder, progress, new HeldChunks(() -> { }));
    }

    /** @param chunks kept up to date with the chunks this device has while the sync runs and after it */
    public Outcome sync(FolderRecord folder, Progress progress, HeldChunks chunks) throws SyncException, IOException {
        refuseWhileRemoving(folder);
        try (StateLock ignored = StateLock.acquire(state.folderDir(folder.id()), Duration.ZERO)) {
            refuseWhileRemoving(folder);
            Tally tally = new Tally(progress, chunks);
            try {
                for (int attempt = 0; attempt < MAX_PUSH_ATTEMPTS; ) {
                    Outcome o = attempt(folder, progress, tally);
                    if (o != null) {
                        return o;
                    }
                    if (tally.holding) {
                        tally.holding = false;
                    } else {
                        attempt++;
                    }
                }
            } finally {
                if (tally.leftoverFiles > 0) {
                    progress.removedLeftovers(tally.leftoverFiles, tally.leftoverBytes);
                }
            }
            throw new SyncException(ErrorCode.SERVER_KEPT_CHANGING,
                    "the server kept changing while '" + folder.name() + "' was synced; sync again");
        } catch (LockTimeoutException e) {
            throw new SyncException(ErrorCode.SYNC_ALREADY_RUNNING,
                    "a sync of '" + folder.name() + "' is already running");
        } catch (StatusRuntimeException e) {
            switch (SyncRunner.code(e)) {
                case SHARE_ENDED -> throw new ShareEndedException(folder.name());
                case SHARE_STOPPED -> throw new SyncException(ErrorCode.SHARE_STOPPED,
                        "'" + folder.name() + "': " + ShareStopped.DESCRIPTION);
                default -> throw e;
            }
        }
    }

    private void refuseWhileRemoving(FolderRecord folder) throws SyncException, IOException {
        if (FolderRemovalState.read(state.root(), folder.id()).isPresent()) {
            throw new SyncException(ErrorCode.FOLDER_BEING_REMOVED, "'" + folder.name()
                    + "' is being removed from this device; run 'nodefilesync folder remove " + folder.name()
                    + "' again to finish");
        }
    }

    /** The version of the folder the server holds now, without its entries. */
    public long serverVersion(String folderId) throws SyncException {
        try {
            return stub().getManifest(TGetManifestRequest.newBuilder().setHeader(header()).setFolderId(folderId)
                    .setVersionOnly(true).build()).getManifest().getVersion();
        } catch (StatusRuntimeException e) {
            if (SyncRunner.code(e) == ErrorCode.SHARE_ENDED) {
                throw new ShareEndedException(folderId);
            }
            if (e.getStatus().getCode() == Status.Code.NOT_FOUND) {
                throw new SyncException(ErrorCode.SHARE_NOT_FOUND,
                        "the server has no shared folder with id " + folderId);
            }
            throw e;
        }
    }

    /** The server version this device last synced the folder to; 0 when it never did. */
    public long syncedVersion(String folderId) throws IOException {
        Long known = syncedVersions.get(folderId);
        if (known == null) {
            known = readManifest(state.folderFile(folderId, LAST_SENT_FILE)).getVersion();
            syncedVersions.put(folderId, known);
        }
        return known;
    }

    /** Tells the server this device no longer holds the folder; the server stops counting it as a member. */
    public void leave(String folderId) {
        stub().leaveFolder(TLeaveFolderRequest.newBuilder().setHeader(header()).setFolderId(folderId).build());
    }

    /**
     * The server's manifest of a folder, with this device's clock offset.
     *
     * @throws SyncException if the server has no folder with that id
     */
    public TGetManifestResponse manifest(String folderId) throws SyncException {
        try {
            return stub().getManifest(TGetManifestRequest.newBuilder().setHeader(header()).setFolderId(folderId)
                    .build());
        } catch (StatusRuntimeException e) {
            if (SyncRunner.code(e) == ErrorCode.SHARE_ENDED) {
                throw new ShareEndedException(folderId);
            }
            if (e.getStatus().getCode() == Status.Code.NOT_FOUND) {
                throw new SyncException(ErrorCode.SHARE_NOT_FOUND,
                        "the server has no shared folder with id " + folderId);
            }
            throw e;
        }
    }

    /** One pass: download, upload and push. Null when another device pushed first and the pass must start over. */
    private Outcome attempt(FolderRecord folder, Progress progress, Tally tally) throws SyncException, IOException {
        Path root = folder.localPath();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new SyncException(ErrorCode.LOCAL_FOLDER_MISSING,
                    "the folder " + root + " is missing or is not a folder; nothing was synced");
        }
        Path lastSentFile = state.folderFile(folder.id(), LAST_SENT_FILE);
        TMetadata lastSentManifest = readManifest(lastSentFile);
        Map<String, TFileMetadata> lastSent = byPath(lastSentManifest);
        TGetManifestResponse answer = serverManifest(folder, lastSentManifest);
        TMetadata server = answer.getManifest();
        long offset = answer.getClockOffsetMillis();
        Path temp = tempRoot(folder);
        Path waitingFile = state.folderFile(folder.id(), WAITING_FILE);
        Map<String, TWaitingReplace> waiting = readWaiting(waitingFile);
        tally.notTaken.clear();
        tally.notReady.clear();
        tally.unfinished.clear();
        tally.deviceNames.clear();
        tally.deviceNames.putAll(answer.getDeviceNamesMap());
        tally.kept.clear();
        tally.deletionsStopped = "";
        tally.names = new DiskNames(folder.localPath().toAbsolutePath().normalize());

        retryWaiting(folder, temp, server.getVersion(), offset, waiting, tally);

        ExcludeMatcher excludes = ExcludeMatcher.compile(folder.excludes(), CaseSensitivity.forCurrentOs());
        ManifestBuilder builder = new ManifestBuilder(root, ChunkerVersion.current(), lastSent.keySet(),
                dir -> excludes.isExcluded(dir, true, false), hashes);
        TMetadata scanned;
        try {
            scanned = builder.build();
        } catch (UnreadableRootException e) {
            throw new SyncException(e.code(), e.getMessage());
        }
        Map<String, TFileMetadata> local = new LinkedHashMap<>();
        Map<String, TFileMetadata> onDisk = new HashMap<>();
        Set<String> excludedParents = new HashSet<>();
        Set<String> localParents = new HashSet<>();
        for (TFileMetadata f : scanned.getFilesList()) {
            String path = relativePath(f);
            if (notSynced(path, f, excludes)) {
                if (isExcluded(path, f, excludes)) {
                    addParents(excludedParents, path);
                }
                continue;
            }
            addParents(localParents, path);
            onDisk.put(path, f);
            TFileMetadata.Builder entry = f.toBuilder().setId("");
            if (f.getModifiedTimeMillis() != 0) {
                entry.setModifiedTimeMillis(f.getModifiedTimeMillis() - offset);
            }
            local.put(path, entry.build());
        }
        tally.chunks.replaceFiles(onDisk.entrySet().stream()
                .filter(e -> e.getValue().getEntryType() == EEntryType.E_ENTRY_TYPE_FILE)
                .map(e -> new HeldChunks.HeldFile(tally.names.path(e.getKey()), e.getValue().getSize(),
                        e.getValue().getModifiedTimeMillis(), e.getValue().getChunksList())).toList());
        List<RefusedEntry> refusedHere = new ArrayList<>();
        Set<String> blocked = new HashSet<>(waiting.keySet());
        for (RefusedEntry r : builder.refusedEntries()) {
            if (isExcludedOnDisk(root, r.relativePath(), excludes)) {
                continue;
            }
            blocked.add(r.relativePath());
            if (r.reason().startsWith("could not be read")) {
                tally.notReady.add(r.relativePath());
            } else {
                refusedHere.add(r);
            }
        }
        for (String changing : builder.changingFiles()) {
            if (!isExcludedOnDisk(root, changing, excludes)) {
                blocked.add(changing);
                tally.notReady.add(changing);
            }
        }
        blocked.addAll(builder.skippedLinks());

        Map<String, TFileMetadata> onServer = new HashMap<>();
        Map<String, TFileMetadata> notes = new HashMap<>();
        for (TFileMetadata f : server.getFilesList()) {
            (f.getDeleted() ? notes : onServer).put(relativePath(f), f);
        }
        boolean mayDelete = deletionsAllowed(folder, tally);
        Set<String> refusedParents = new HashSet<>();
        for (RefusedEntry r : refusedHere) {
            refusedParents.add(parentOf(r.relativePath()));
        }
        List<TFileMetadata> toDelete = new ArrayList<>();
        List<TFileMetadata> toApply = new ArrayList<>();
        Set<String> pendingDeletes = new LinkedHashSet<>();
        Map<String, String> localByFold = new HashMap<>();
        local.keySet().forEach(p -> localByFold.put(WindowsNameValidator.caseFold(p), p));
        List<TFileMetadata> removedEarly = new ArrayList<>();
        if (mayDelete) {
            removeCaseRenamed(folder, onServer, notes, local, onDisk, localByFold, blocked, removedEarly, tally);
        }
        notes.keySet().stream().filter(path -> isUnder(path, blocked)).forEach(pendingDeletes::add);
        List<TFileMetadata> typeDeletes = new ArrayList<>();
        List<TFileMetadata> typeReceive = new ArrayList<>();
        List<TFileMetadata> toSend = new ArrayList<>();
        List<TFileMetadata> toReceive = new ArrayList<>();
        Map<String, TFileMetadata> agreed = new HashMap<>();
        Set<String> paths = new TreeSet<>(local.keySet());
        paths.addAll(onServer.keySet());
        for (String path : paths) {
            TFileMetadata l = local.get(path);
            TFileMetadata s = onServer.get(path);
            TFileMetadata b = lastSent.get(path);
            if (isUnder(path, blocked) || (s != null && notSynced(path, s, excludes))) {
                continue;
            }
            if (l == null) {
                String clash = localByFold.get(WindowsNameValidator.caseFold(path));
                boolean renamedHere = clash != null && b != null && sameContent(b, s) && !onServer.containsKey(clash);
                if (clash != null && !renamedHere) {
                    tally.notTaken.put(path, new RefusedEntry(path, "its name differs only in case from " + clash));
                } else if (b == null || !sameContent(b, s)) {
                    toReceive.add(s);
                } else if (mayDelete && !renamedToRefusedName(path, local, refusedParents)) {
                    toDelete.add(b.toBuilder().clearChunks().setDeleted(true).build());
                }
            } else if (s == null) {
                TFileMetadata note = notes.get(path);
                if (note != null && DeletedVersion.matches(l, note)) {
                    pendingDeletes.add(path);
                    if (mayDelete) {
                        toApply.add(l);
                        tally.deletedBy.put(path, tally.deviceName(note.getDeletedBy()));
                    }
                } else if (l.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY && excludedParents.contains(path)
                        && !localParents.contains(path)) {
                    tally.kept.put(path, new RefusedEntry(path, KEPT_EXCLUDED));
                } else {
                    toSend.add(l);
                }
            } else if (sameContent(l, s)) {
                agreed.put(path, s);
            } else if (l.getEntryType() != s.getEntryType()) {
                if (b != null && sameContent(l, b)) {
                    typeReceive.add(s);
                } else if (b != null && sameContent(b, s) && mayDelete) {
                    typeDeletes.add(b.toBuilder().clearChunks().setDeleted(true).build());
                    toSend.add(l);
                } else {
                    tally.notTaken.put(path, new RefusedEntry(path, "it is a " + kind(s) + " on the server and a "
                            + kind(l) + " here"));
                    blocked.add(path);
                }
            } else {
                SyncAction action = detector.decide(snapshot(l), snapshot(s),
                        Optional.ofNullable(b).map(FolderSync::snapshot));
                if (action == SyncAction.UPLOAD) {
                    toSend.add(l);
                } else if (action == SyncAction.DOWNLOAD) {
                    toReceive.add(s);
                }
            }
        }

        List<TFileMetadata> typeAfter = new ArrayList<>();
        for (TFileMetadata s : typeReceive) {
            String path = relativePath(s);
            TFileMetadata l = local.get(path);
            Path target = tally.names.path(path);
            if (l.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY) {
                typeAfter.add(s);
            } else if (isUnchanged(target, l, onDisk.get(path))) {
                Files.delete(target);
                onDisk.remove(path);
                toReceive.add(s);
            } else {
                tally.notReady.add(path);
            }
        }
        receive(folder, temp, toReceive, onDisk, offset, server.getVersion(), waiting, tally, agreed, progress);
        writeWaiting(waitingFile, waiting);
        cleanTemp(temp, waiting.keySet(), tally);

        if (!deletionsAllowed(folder, tally)) {
            toDelete.clear();
            toApply.clear();
        }
        List<TFileMetadata> removed = applyDeletions(folder, toApply, onDisk, excludes, tally, toSend);
        removed.addAll(removedEarly);
        replaceFolders(folder, typeAfter, onDisk, offset, server.getVersion(), waiting, tally, agreed, progress,
                temp);
        writeWaiting(waitingFile, waiting);
        removed.forEach(r -> pendingDeletes.remove(relativePath(r)));
        toSend.forEach(r -> pendingDeletes.remove(relativePath(r)));
        tally.notReady.addAll(pendingDeletes);
        Set<String> deletePaths = new HashSet<>();
        toDelete.forEach(d -> deletePaths.add(relativePath(d)));
        boolean holding = !toDelete.isEmpty() && !deletionHold.isZero() && !tally.held.containsAll(deletePaths);
        if (holding) {
            tally.held = deletePaths;
            progress.holding(toDelete.size(), deletionHold);
            Set<String> deleteFolds = new HashSet<>();
            deletePaths.forEach(p -> deleteFolds.add(WindowsNameValidator.caseFold(p)));
            Set<String> typePaths = new HashSet<>();
            typeDeletes.forEach(d -> typePaths.add(relativePath(d)));
            toSend.removeIf(f -> typePaths.contains(relativePath(f))
                    || deleteFolds.contains(WindowsNameValidator.caseFold(relativePath(f)))
                    && !onServer.containsKey(relativePath(f)));
            typeDeletes.clear();
            toDelete.clear();
        }

        long version = server.getVersion();
        long reported = pendingDeletes.isEmpty() ? version : Math.min(version, lastSentManifest.getVersion());
        List<RefusedEntry> refusedByServer = new ArrayList<>();
        boolean incomplete = false;
        Set<String> refusedPaths = new HashSet<>();
        List<TFileMetadata> pushEntries = new ArrayList<>(typeDeletes);
        pushEntries.addAll(toSend);
        pushEntries.addAll(toDelete);
        if (!pushEntries.isEmpty()) {
            TPushResponse response = send(folder, pushEntries, server.getVersion(), progress, tally);
            if (response == null) {
                saveLastSent(lastSentFile, folder, lastSent, agreed, List.of(), List.of(), Set.of(), local, onServer,
                        excludes, reported);
                return null;
            }
            for (TRefusedPath r : response.getRefusedList()) {
                refusedByServer.add(new RefusedEntry(r.getPath(), r.getReason()));
                refusedPaths.add(r.getPath());
            }
            version = response.getNewVersion();
            incomplete = response.getServerCopyIncomplete() || response.getMissingChunkIdsCount() > 0;
            tally.sent += toSend.size() - refusedByServer.size();
            tally.deleted += toDelete.size();
            toDelete.forEach(d -> progress.deleted(relativePath(d), ""));
        }
        removed.addAll(toDelete);
        saveLastSent(lastSentFile, folder, lastSent, agreed, toSend, removed, refusedPaths, local, onServer, excludes,
                reported);
        if (holding) {
            try {
                pause.sleep(deletionHold);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SyncException(ErrorCode.SYNC_INTERRUPTED,
                        "interrupted while the deletions were held back");
            }
            tally.holding = true;
            return null;
        }

        return new Outcome(version, tally.sent, tally.uploaded, refusedHere, refusedByServer,
                incomplete || tally.serverCopyIncomplete, tally.received, List.copyOf(tally.notTaken.values()),
                List.copyOf(tally.notReady), List.copyOf(new TreeSet<>(waiting.keySet())), tally.pausedForSpace,
                offset, answer.getClockWarningMillis(), tally.deleted, tally.deletionsStopped, tally.applied,
                List.copyOf(tally.kept.values()), List.copyOf(tally.skippedDevices));
    }

    /**
     * Removes each local entry that another device renamed only in letter case: the server holds the new
     * name and a deletion note for the old one, which is still here unchanged. The old name goes before the
     * new one is written, so a case-insensitive disk never holds both as one file. Deeper entries go first;
     * a folder that is not empty stays and its new name is reported as not taken.
     */
    private void removeCaseRenamed(FolderRecord folder, Map<String, TFileMetadata> onServer,
                                   Map<String, TFileMetadata> notes, Map<String, TFileMetadata> local,
                                   Map<String, TFileMetadata> onDisk, Map<String, String> localByFold,
                                   Set<String> blocked, List<TFileMetadata> removed, Tally tally) {
        Map<String, String> renamed = new HashMap<>();
        for (String path : onServer.keySet()) {
            String old = local.containsKey(path) ? null : localByFold.get(WindowsNameValidator.caseFold(path));
            TFileMetadata note = old == null ? null : notes.get(old);
            if (note != null && !onServer.containsKey(old) && DeletedVersion.matches(local.get(old), note)
                    && !isUnder(path, blocked) && !isUnder(old, blocked)) {
                renamed.put(old, path);
            }
        }
        List<String> olds = new ArrayList<>(renamed.keySet());
        olds.sort(Comparator.comparingInt((String p) -> p.split("/").length).reversed().thenComparing(p -> p));
        for (String old : olds) {
            TFileMetadata l = local.get(old);
            Path target = tally.names.path(old);
            try {
                if (l.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY) {
                    if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
                        continue;
                    }
                    Files.delete(target);
                } else if (isUnchanged(target, l, onDisk.get(old))) {
                    Files.delete(target);
                } else {
                    continue;
                }
            } catch (DirectoryNotEmptyException e) {
                continue;
            } catch (IOException e) {
                tally.notTaken.put(old, new RefusedEntry(old, "it could not be removed: " + e.getMessage()));
                continue;
            }
            removed.add(l);
            local.remove(old);
            onDisk.remove(old);
            localByFold.remove(WindowsNameValidator.caseFold(old));
            tally.applied++;
            tally.wrote(old);
            tally.progress.deleted(old, tally.deviceName(notes.get(old).getDeletedBy()));
        }
    }

    /**
     * Replaces each local folder by the server's entry of another kind, once the files deleted from it have
     * been removed. A folder that still holds files is left and tried again next time.
     */
    private void replaceFolders(FolderRecord folder, List<TFileMetadata> entries, Map<String, TFileMetadata> onDisk,
                                long offset, long version, Map<String, TWaitingReplace> waiting, Tally tally,
                                Map<String, TFileMetadata> agreed, Progress progress, Path temp) throws IOException {
        List<TFileMetadata> ready = new ArrayList<>();
        for (TFileMetadata s : entries) {
            String path = relativePath(s);
            try {
                Files.deleteIfExists(tally.names.path(path));
                onDisk.remove(path);
                ready.add(s);
            } catch (DirectoryNotEmptyException e) {
                tally.notReady.add(path);
            }
        }
        if (!ready.isEmpty()) {
            receive(folder, temp, ready, onDisk, offset, version, waiting, tally, agreed, progress);
        }
    }

    /**
     * Removes what another device deleted, children before their folder. A file goes only if it is still the
     * scanned one; a folder only when empty. A folder that still holds files to keep is sent as live, and one
     * holding only excluded content is kept and reported.
     *
     * @return the entries removed
     */
    private List<TFileMetadata> applyDeletions(FolderRecord folder, List<TFileMetadata> toApply,
                                               Map<String, TFileMetadata> onDisk, ExcludeMatcher excludes,
                                               Tally tally, List<TFileMetadata> toSend) {
        Path root = folder.localPath().toAbsolutePath().normalize();
        List<TFileMetadata> ordered = new ArrayList<>(toApply);
        ordered.sort(Comparator.comparingInt((TFileMetadata f) -> relativePath(f).split("/").length).reversed()
                .thenComparing(FolderSync::relativePath));
        List<TFileMetadata> removed = new ArrayList<>();
        for (TFileMetadata l : ordered) {
            String path = relativePath(l);
            Path target = tally.names.path(path).normalize();
            if (!target.startsWith(root) || target.equals(root)) {
                continue;
            }
            try {
                if (l.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY) {
                    removeFolder(root, target, l, excludes, tally, toSend, removed);
                } else if (isUnchanged(target, l, onDisk.get(path))) {
                    Files.delete(target);
                    removed.add(l);
                    tally.applied++;
                    tally.wrote(path);
                    tally.progress.deleted(path, tally.deletedBy.getOrDefault(path, ""));
                } else {
                    tally.notReady.add(path);
                }
            } catch (IOException e) {
                tally.notTaken.put(path, new RefusedEntry(path, "it could not be removed: " + e.getMessage()));
            }
        }
        return removed;
    }

    private void removeFolder(Path root, Path target, TFileMetadata l, ExcludeMatcher excludes, Tally tally,
                              List<TFileMetadata> toSend, List<TFileMetadata> removed) throws IOException {
        String path = relativePath(l);
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            tally.notReady.add(path);
            return;
        }
        try {
            Files.delete(target);
            removed.add(l);
            tally.applied++;
            tally.wrote(path);
            tally.progress.deleted(path, tally.deletedBy.getOrDefault(path, ""));
        } catch (DirectoryNotEmptyException e) {
            if (holdsOnlyExcluded(root, target, excludes)) {
                tally.kept.put(path, new RefusedEntry(path, KEPT_EXCLUDED));
            } else {
                toSend.add(l);
            }
        }
    }

    /** True when nothing under the folder is a file or link that is not excluded. */
    private static boolean holdsOnlyExcluded(Path root, Path dir, ExcludeMatcher excludes) throws IOException {
        try (Stream<Path> all = Files.walk(dir)) {
            for (Path p : all.toList()) {
                if (p.equals(dir)) {
                    continue;
                }
                boolean isDir = Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS);
                String relative = root.relativize(p).toString().replace('\\', '/');
                if (!isDir && !excludes.isExcluded(relative, false, Files.isSymbolicLink(p))) {
                    return false;
                }
            }
        }
        return true;
    }

    /** True when the path still holds the scanned version: same size and time for a file, same target for a link. */
    static boolean isUnchanged(Path target, TFileMetadata wanted, TFileMetadata scanned) throws IOException {
        if (wanted.getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK) {
            return Files.isSymbolicLink(target)
                    && Files.readSymbolicLink(target).toString().equals(wanted.getSymlinkTarget());
        }
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        BasicFileAttributes now = Files.readAttributes(target, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return now.isRegularFile() && now.size() == wanted.getSize()
                && now.lastModifiedTime().toMillis() == scanned.getModifiedTimeMillis();
    }

    /** Whether an entry that has no type yet is excluded, taking its kind (folder, link or file) from the disk. */
    private static boolean isExcludedOnDisk(Path root, String path, ExcludeMatcher excludes) {
        Path onDisk = root.resolve(path);
        return excludes.isExcluded(path, Files.isDirectory(onDisk, LinkOption.NOFOLLOW_LINKS),
                Files.isSymbolicLink(onDisk));
    }

    private static boolean isExcluded(String path, TFileMetadata f, ExcludeMatcher excludes) {
        return excludes.isExcluded(path, f.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY,
                f.getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK);
    }

    /** Adds every folder above the path. */
    private static void addParents(Set<String> parents, String path) {
        for (String p = parentOf(path); !p.isEmpty(); p = parentOf(p)) {
            parents.add(p);
        }
    }

    /** Uploads the missing chunks and pushes the entries; null when another device pushed first. */
    private TPushResponse send(FolderRecord folder, List<TFileMetadata> entries, long base, Progress progress,
                               Tally tally) throws SyncException, IOException {
        Map<String, FileRange> sources = chunkSources(tally.names, entries);
        if (!sources.isEmpty()) {
            List<String> missing = stub().queryMissingChunks(TQueryMissingChunksRequest.newBuilder()
                    .setHeader(header()).setFolderId(folder.id()).addAllChunkIds(sources.keySet()).build())
                    .getMissingChunkIdsList();
            tally.uploaded += upload(folder, missing, sources, progress);
        }
        TMetadata proposal = TMetadata.newBuilder().setId(folder.id()).setChunkerVersion(ChunkerVersion.current().id())
                .addAllFiles(entries).build();
        for (int attempt = 0; attempt < MAX_PUSH_ATTEMPTS; attempt++) {
            TPushResponse response = stub().push(TPushRequest.newBuilder().setHeader(header())
                    .setFolderId(folder.id()).setBaseVersion(base).setManifest(proposal).build());
            if (response.getAccepted() && response.getMissingChunkIdsCount() == 0) {
                return response;
            }
            if (response.getMissingChunkIdsCount() == 0) {
                return null;
            }
            tally.uploaded += upload(folder, response.getMissingChunkIdsList(), sources, progress);
            base = response.getAccepted() ? response.getNewVersion() : base;
        }
        throw new SyncException(ErrorCode.SERVER_KEPT_ASKING,
                "the server kept asking for chunks of '" + folder.name() + "'; sync again");
    }

    /**
     * Records what both sides now agree on: the earlier record without entries that are excluded or gone
     * from both sides or just deleted, plus the entries taken from or accepted by the server.
     */
    private void saveLastSent(Path file, FolderRecord folder, Map<String, TFileMetadata> lastSent,
                              Map<String, TFileMetadata> agreed, List<TFileMetadata> pushed,
                              List<TFileMetadata> deleted, Set<String> refused,
                              Map<String, TFileMetadata> local, Map<String, TFileMetadata> onServer,
                              ExcludeMatcher excludes, long version) throws IOException {
        Map<String, TFileMetadata> next = new LinkedHashMap<>(lastSent);
        next.entrySet().removeIf(e -> notSynced(e.getKey(), e.getValue(), excludes)
                || (!local.containsKey(e.getKey()) && !onServer.containsKey(e.getKey())));
        next.putAll(agreed);
        deleted.forEach(f -> next.remove(relativePath(f)));
        for (TFileMetadata f : pushed) {
            if (!refused.contains(relativePath(f))) {
                next.put(relativePath(f), f);
            }
        }
        AtomicFiles.writeAtomic(file, TMetadata.newBuilder().setId(folder.id()).setVersion(version)
                .addAllFiles(next.values()).build().toByteArray());
        syncedVersions.put(folder.id(), version);
    }

    /** Creates the received folders and links, then downloads the received files if the disk has room. */
    private void receive(FolderRecord folder, Path temp, List<TFileMetadata> entries, Map<String, TFileMetadata> onDisk,
                         long offset, long version, Map<String, TWaitingReplace> waiting, Tally tally,
                         Map<String, TFileMetadata> agreed, Progress progress) throws IOException {
        Path root = folder.localPath().toAbsolutePath().normalize();
        List<TFileMetadata> files = new ArrayList<>();
        for (TFileMetadata s : entries) {
            String path = relativePath(s);
            Path target = tally.names.path(path).normalize();
            if (!target.startsWith(root) || target.equals(root)) {
                tally.notTaken.put(path, new RefusedEntry(path, "it would land outside the folder"));
            } else if (s.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY) {
                Files.createDirectories(target);
                agreed.put(path, s);
                tally.received++;
                tally.wrote(path);
            } else if (s.getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK) {
                Path to = target.getParent().resolve(s.getSymlinkTarget()).normalize();
                if (!to.startsWith(root)) {
                    tally.notTaken.put(path, new RefusedEntry(path, "the link points outside the folder"));
                    continue;
                }
                Files.createDirectories(target.getParent());
                Files.deleteIfExists(target);
                Files.createSymbolicLink(target, Path.of(s.getSymlinkTarget()));
                agreed.put(path, s);
                tally.received++;
                tally.wrote(path);
            } else {
                files.add(s);
            }
        }
        if (files.isEmpty()) {
            return;
        }
        long need = 0;
        long largest = 0;
        long alreadyHere = 0;
        for (TFileMetadata s : files) {
            removeUnwantedChunks(temp, s, tally);
            need += s.getSize();
            largest = Math.max(largest, s.getSize());
            alreadyHere += stagedBytes(temp, s);
        }
        if (disk.usableBytes(temp) < need - alreadyHere + largest) {
            pauseForSpace(files, tally);
            return;
        }
        progress.transferred(0, need);
        try (ChunkDownload download = new ChunkDownload(assembler, tally.chunks, serverSource(folder.id()),
                () -> PeerSources.find(channel, credentials, clock, folder.id()))) {
            long done = 0;
            for (List<TFileMetadata> group : downloadGroups(files)) {
                try {
                    download.fetch(group.stream().map(s -> new ChunkDownload.WantedFile(
                            fileTemp(temp, relativePath(s)), s.getChunksList())).toList());
                } catch (InsufficientDiskSpaceException e) {
                    pauseForSpace(files, tally);
                    return;
                } finally {
                    tally.skippedDevices.addAll(download.skippedDevices());
                }
                if (!placeGroup(folder, temp, group, onDisk, offset, version, waiting, tally, agreed, done, need)) {
                    pauseForSpace(files, tally);
                    return;
                }
                done += totalSize(group);
            }
        }
    }

    /** Stops the download until the disk has room; the chunks already here are kept. */
    private static void pauseForSpace(List<TFileMetadata> files, Tally tally) {
        tally.pausedForSpace = true;
        files.forEach(s -> tally.unfinished.add(relativePath(s)));
    }

    /** The bytes of the file's chunks that an earlier sync already downloaded. */
    private static long stagedBytes(Path temp, TFileMetadata s) throws IOException {
        Set<String> staged = new HashSet<>(FileAssembler.stagedChunks(fileTemp(temp, relativePath(s))).keySet());
        long bytes = 0;
        for (TFileChunkMetadata c : s.getChunksList()) {
            if (staged.remove(c.getId())) {
                bytes += c.getLength();
            }
        }
        return bytes;
    }

    private static long totalSize(List<TFileMetadata> files) {
        return files.stream().mapToLong(TFileMetadata::getSize).sum();
    }

    /** Splits the files, in order, into groups of limited size. A larger file is a group of its own. */
    private static List<List<TFileMetadata>> downloadGroups(List<TFileMetadata> files) {
        List<List<TFileMetadata>> groups = new ArrayList<>();
        long size = 0;
        for (TFileMetadata s : files) {
            if (groups.isEmpty() || size + s.getSize() > DOWNLOAD_GROUP_BYTES) {
                groups.add(new ArrayList<>());
                size = 0;
            }
            groups.getLast().add(s);
            size += s.getSize();
        }
        return groups;
    }

    /** The server as one of the places chunks come from. */
    private ChunkSource serverSource(String folderId) {
        return new ChunkSource() {
            @Override
            public String name() {
                return SERVER_NAME;
            }

            @Override
            public Set<String> held(Collection<String> chunkIds) {
                return Set.copyOf(chunkIds);
            }

            @Override
            public Optional<byte[]> fetch(String chunkId) throws IOException {
                try {
                    return Optional.of(download(folderId, chunkId, ChunkerVersion.current().maxChunkSize()));
                } catch (StatusRuntimeException e) {
                    if (SyncRunner.code(e) == ErrorCode.CHUNK_NOT_ON_SERVER) {
                        return Optional.empty();
                    }
                    throw e;
                }
            }
        };
    }

    /**
     * Swaps in the files of one group. {@code done} of the {@code need} bytes belong to earlier groups.
     * False when the disk is full and the download must stop.
     */
    private boolean placeGroup(FolderRecord folder, Path temp, List<TFileMetadata> group,
                               Map<String, TFileMetadata> onDisk, long offset, long version,
                               Map<String, TWaitingReplace> waiting, Tally tally, Map<String, TFileMetadata> agreed,
                               long done, long need) throws IOException {
        long downloaded = done;
        for (TFileMetadata s : group) {
            String path = relativePath(s);
            TFileMetadata here = onDisk.get(path);
            PreviousFileState previous = here == null ? PreviousFileState.none()
                    : new PreviousFileState(true, here.getSize(), here.getModifiedTimeMillis());
            Placed placed = place(folder, temp, s, previous, offset, tally);
            downloaded += s.getSize();
            tally.progress.transferred(downloaded, need);
            if (placed == Placed.DONE) {
                agreed.put(path, s);
                tally.received++;
                tally.wrote(path);
            } else if (placed == Placed.WAITING) {
                waiting.put(path, TWaitingReplace.newBuilder().setPath(path).setEntry(s)
                        .setPreviousExisted(previous.existed()).setPreviousSize(previous.size())
                        .setPreviousMtimeMillis(previous.modifiedTimeMillis()).setManifestVersion(version).build());
            } else if (placed == Placed.TARGET_CHANGED) {
                tally.notReady.add(path);
            } else if (placed == Placed.NO_SPACE) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tries again each download that waited for an open file. It is dropped when the server's manifest
     * or the local file changed since it was downloaded; the normal rules then decide, and use its chunks
     * if they still want the file.
     */
    private void retryWaiting(FolderRecord folder, Path temp, long version, long offset,
                              Map<String, TWaitingReplace> waiting, Tally tally) throws IOException {
        for (TWaitingReplace w : List.copyOf(waiting.values())) {
            PreviousFileState previous = new PreviousFileState(w.getPreviousExisted(), w.getPreviousSize(),
                    w.getPreviousMtimeMillis());
            Placed placed = w.getManifestVersion() == version
                    ? place(folder, temp, w.getEntry(), previous, offset, tally) : Placed.TARGET_CHANGED;
            if (placed == Placed.WAITING) {
                continue;
            }
            waiting.remove(w.getPath());
            if (placed == Placed.DONE) {
                tally.received++;
                tally.wrote(w.getPath());
            } else if (placed == Placed.NO_SPACE) {
                tally.pausedForSpace = true;
            }
        }
    }

    /** Swaps in one file from its temporary folder, downloading from the server any chunk still missing there. */
    private Placed place(FolderRecord folder, Path temp, TFileMetadata s, PreviousFileState previous, long offset,
                         Tally tally) throws IOException {
        String path = relativePath(s);
        Path dir = fileTemp(temp, path);
        String diskPath = tally.names.relative(path);
        List<IncomingChunk> chunks = new ArrayList<>();
        for (TFileChunkMetadata c : s.getChunksList()) {
            chunks.add(new IncomingChunk(c.getId(),
                    () -> new ByteArrayInputStream(download(folder.id(), c.getId(), c.getLength()))));
        }
        try {
            assembler.apply(folder.localPath(), dir, diskPath, chunks, previous);
        } catch (FileStillOpenException e) {
            return Placed.WAITING;
        } catch (TargetChangedSinceScanException e) {
            return Placed.TARGET_CHANGED;
        } catch (InsufficientDiskSpaceException e) {
            return Placed.NO_SPACE;
        } catch (UnsafeRelativePathException e) {
            tally.notTaken.put(path, new RefusedEntry(path, "it would land outside the folder"));
            return Placed.SKIPPED;
        } catch (ChunkHashMismatchException | AssembledFileHashMismatchException e) {
            tally.unfinished.add(path);
            tally.serverCopyIncomplete = true;
            return Placed.SKIPPED;
        } catch (StatusRuntimeException e) {
            tally.unfinished.add(path);
            if (SyncRunner.code(e) != ErrorCode.CHUNK_NOT_ON_SERVER) {
                throw e;
            }
            tally.serverCopyIncomplete = true;
            return Placed.SKIPPED;
        }
        Path target = tally.names.path(path);
        Files.setLastModifiedTime(target, FileTime.fromMillis(s.getModifiedTimeMillis() + offset));
        setExecutable(target, s.getExecutable());
        // The chunks can be read from the file before their own copies go.
        tally.chunks.addFile(new HeldChunks.HeldFile(target, s.getSize(),
                Files.getLastModifiedTime(target).toMillis(), s.getChunksList()));
        discard(dir, tally);
        return Placed.DONE;
    }

    private byte[] download(String folderId, String chunkId, long length) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        Iterator<TDownloadChunkResponse> parts = stub().downloadChunk(TDownloadChunkRequest.newBuilder()
                .setHeader(header()).setFolderId(folderId).setChunkId(chunkId).build());
        while (parts.hasNext()) {
            parts.next().getData().writeTo(all);
        }
        return TransitCodec.decompress(all.toByteArray(), length);
    }

    /**
     * Temporary space for downloads: in the client state when it is on the folder's disk, so a finished
     * file is swapped in by a rename; otherwise a hidden folder inside the synced folder.
     */
    private Path tempRoot(FolderRecord folder) throws IOException {
        Path inState = Files.createDirectories(state.folderDir(folder.id()).resolve("tmp"));
        if (Files.getFileStore(inState).equals(Files.getFileStore(folder.localPath()))) {
            return inState;
        }
        return folder.localPath().resolve(IN_FOLDER_TEMP);
    }

    private static Path fileTemp(Path temp, String path) {
        return temp.resolve("files").resolve(Chunk.idOf(path.getBytes(StandardCharsets.UTF_8)).substring(0, 32));
    }

    /** Removes the temporary folders of downloads that are neither waiting nor going on in a later sync. */
    private static void cleanTemp(Path temp, Set<String> waiting, Tally tally) throws IOException {
        Path files = temp.resolve("files");
        if (!Files.isDirectory(files)) {
            return;
        }
        Set<Path> keep = new HashSet<>();
        waiting.forEach(p -> keep.add(fileTemp(temp, p)));
        tally.unfinished.forEach(p -> keep.add(fileTemp(temp, p)));
        try (Stream<Path> dirs = Files.list(files)) {
            for (Path d : dirs.toList()) {
                if (!keep.contains(d)) {
                    removeLeftovers(d, Set.of(), tally);
                    discard(d, tally);
                }
            }
        }
    }

    /** Removes what is in the file's temporary folder and is not a chunk of the wanted version. */
    private static void removeUnwantedChunks(Path temp, TFileMetadata wanted, Tally tally) throws IOException {
        Path dir = fileTemp(temp, relativePath(wanted));
        Map<String, Path> staged = FileAssembler.stagedChunks(dir);
        Set<Path> keep = new HashSet<>();
        for (TFileChunkMetadata c : wanted.getChunksList()) {
            Path chunk = staged.get(c.getId());
            if (chunk != null) {
                keep.add(chunk);
            }
        }
        removeLeftovers(dir, keep, tally);
    }

    /** Removes and counts the files in a download's temporary folder, except those to keep. */
    private static void removeLeftovers(Path dir, Set<Path> keep, Tally tally) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.toList()) {
                if (!keep.contains(file)) {
                    tally.leftoverFiles++;
                    tally.leftoverBytes += Files.size(file);
                    discard(file, tally);
                }
            }
        }
    }

    /** Deletes a download's temporary folder, or one file of it, once no other device is reading a chunk from it. */
    private static void discard(Path path, Tally tally) throws IOException {
        tally.chunks.releaseStaged(path);
        deleteTree(path);
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> all = Files.walk(dir)) {
            for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static Map<String, TWaitingReplace> readWaiting(Path file) throws IOException {
        byte[] bytes = AtomicFiles.readOrEmpty(file);
        Map<String, TWaitingReplace> waiting = new LinkedHashMap<>();
        if (bytes.length > 0) {
            TWaitingReplaces.parseFrom(bytes).getFilesList().forEach(w -> waiting.put(w.getPath(), w));
        }
        return waiting;
    }

    private static void writeWaiting(Path file, Map<String, TWaitingReplace> waiting) throws IOException {
        if (waiting.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        AtomicFiles.writeAtomic(file, TWaitingReplaces.newBuilder().addAllFiles(waiting.values()).build().toByteArray());
    }

    private static void setExecutable(Path target, boolean executable) throws IOException {
        PosixFileAttributeView view = Files.getFileAttributeView(target, PosixFileAttributeView.class);
        if (view == null) {
            return;
        }
        Set<PosixFilePermission> perms = new HashSet<>(view.readAttributes().permissions());
        boolean changed = executable ? perms.add(PosixFilePermission.OWNER_EXECUTE)
                : perms.remove(PosixFilePermission.OWNER_EXECUTE);
        if (changed) {
            view.setPermissions(perms);
        }
    }

    /** True for the folder marker, the in-folder temporary space and excluded entries. */
    private static boolean notSynced(String path, TFileMetadata f, ExcludeMatcher excludes) {
        return FolderMarkerFile.isMarkerPath(path) || path.equals(IN_FOLDER_TEMP)
                || path.startsWith(IN_FOLDER_TEMP + "/")
                || excludes.isExcluded(path, f.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY,
                f.getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK);
    }

    /** True when the path is one of the given paths or lies under one of them. */
    private static boolean isUnder(String path, Set<String> paths) {
        for (String p : paths) {
            if (path.equals(p) || path.startsWith(p + "/")) {
                return true;
            }
        }
        return false;
    }

    /** Same kind, bytes, size, executable bit and link target; times are not compared. */
    static boolean sameContent(TFileMetadata a, TFileMetadata b) {
        return a.getEntryType() == b.getEntryType() && a.getCheckSum().equals(b.getCheckSum())
                && a.getSize() == b.getSize() && a.getExecutable() == b.getExecutable()
                && a.getSymlinkTarget().equals(b.getSymlinkTarget());
    }

    private static FileSnapshot snapshot(TFileMetadata f) {
        String content = f.getEntryType().getNumber() + "|" + HexFormat.of().formatHex(f.getCheckSum().toByteArray())
                + "|" + f.getSize() + "|" + f.getExecutable() + "|" + f.getSymlinkTarget();
        return new FileSnapshot(content.getBytes(StandardCharsets.UTF_8), f.getModifiedTimeMillis());
    }

    private static String kind(TFileMetadata f) {
        return switch (f.getEntryType()) {
            case E_ENTRY_TYPE_DIRECTORY -> "folder";
            case E_ENTRY_TYPE_SYMLINK -> "link";
            default -> "file";
        };
    }

    private TGetManifestResponse serverManifest(FolderRecord folder, TMetadata lastSent) throws IOException {
        TGetManifestRequest get = TGetManifestRequest.newBuilder().setHeader(header()).setFolderId(folder.id())
                .setReportsState(true).setAppliedVersion(lastSent.getVersion())
                .setRejoining(lastSent.getFilesCount() == 0 && lastSent.getVersion() == 0
                        && holdsNothingSynced(folder.localPath())).build();
        try {
            return stub().getManifest(get);
        } catch (StatusRuntimeException e) {
            if (e.getStatus().getCode() != Status.Code.NOT_FOUND) {
                throw e;
            }
        }
        stub().createFolder(TCreateFolderRequest.newBuilder().setHeader(header()).setFolderId(folder.id())
                .setName(folder.name()).build());
        return stub().getManifest(get.toBuilder().setHeader(header()).build());
    }

    /** True when the folder holds nothing but its own marker and the temporary space. */
    private static boolean holdsNothingSynced(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return true;
        }
        try (Stream<Path> entries = Files.list(root)) {
            return entries.allMatch(p -> FolderMarkerFile.isMarkerPath(p.getFileName().toString())
                    || p.getFileName().toString().equals(IN_FOLDER_TEMP));
        }
    }

    /**
     * True when the folder exists and its marker holds the folder's id; otherwise nothing is deleted, sent
     * or applied, and the reason is kept.
     */
    private static boolean deletionsAllowed(FolderRecord folder, Tally tally) throws IOException {
        if (!Files.isDirectory(folder.localPath(), LinkOption.NOFOLLOW_LINKS)) {
            tally.deletionsStopped = "the folder is missing; nothing is deleted";
            return false;
        }
        if (FolderMarkerFile.read(folder.localPath()).map(folder.id()::equals).orElse(false)) {
            return true;
        }
        tally.deletionsStopped = "the folder marker is missing or holds another folder id; nothing is deleted";
        return false;
    }

    /**
     * True when a refused name sits where the missing path was, or where a folder above it was, so the
     * path may have been renamed to the refused name; its deletion waits until the name is fixed.
     */
    private static boolean renamedToRefusedName(String path, Map<String, TFileMetadata> local,
                                                Set<String> refusedParents) {
        String current = path;
        while (true) {
            String parent = parentOf(current);
            if (refusedParents.contains(parent)) {
                return true;
            }
            if (parent.isEmpty() || local.containsKey(parent)) {
                return false;
            }
            current = parent;
        }
    }

    private static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    private long upload(FolderRecord folder, List<String> ids, Map<String, FileRange> sources, Progress progress)
            throws SyncException, IOException {
        long total = 0;
        for (String id : ids) {
            FileRange s = sources.get(id);
            if (s == null) {
                throw new SyncException(ErrorCode.CHUNK_NOT_HELD,
                        "the server asked for a chunk '" + folder.name() + "' does not have; sync again");
            }
            total += s.length();
        }
        long done = 0;
        progress.transferred(0, total);
        for (String id : ids) {
            FileRange s = sources.get(id);
            byte[] bytes = read(s);
            if (!Chunk.idOf(bytes).equals(id)) {
                throw new SyncException(ErrorCode.FILE_CHANGED_WHILE_SENT, folder.localPath().relativize(s.file())
                        + " changed while '" + folder.name() + "' was being sent; sync again");
            }
            send(folder.id(), id, TransitCodec.compress(bytes));
            done += s.length();
            progress.transferred(done, total);
        }
        return done;
    }

    private void send(String folderId, String chunkId, byte[] compressed) throws SyncException, IOException {
        CompletableFuture<TUploadChunkResponse> done = new CompletableFuture<>();
        StreamObserver<TUploadChunkRequest> out = async.withDeadlineAfter(CALL_SECONDS, TimeUnit.SECONDS)
                .uploadChunk(new StreamObserver<>() {
                    @Override
                    public void onNext(TUploadChunkResponse value) {
                        done.complete(value);
                    }

                    @Override
                    public void onError(Throwable t) {
                        done.completeExceptionally(t);
                    }

                    @Override
                    public void onCompleted() {
                        done.complete(TUploadChunkResponse.getDefaultInstance());
                    }
                });
        out.onNext(TUploadChunkRequest.newBuilder().setHeader(header()).setFolderId(folderId).setChunkId(chunkId)
                .setData(ByteString.copyFrom(compressed)).build());
        out.onCompleted();
        try {
            done.get(CALL_SECONDS + 5, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof StatusRuntimeException s) {
                throw s;
            }
            throw new IOException(e.getCause());
        } catch (TimeoutException e) {
            throw new StatusRuntimeException(Status.DEADLINE_EXCEEDED);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SyncException(ErrorCode.SYNC_INTERRUPTED, "interrupted while sending a chunk");
        }
    }

    private SyncServiceGrpc.SyncServiceBlockingStub stub() {
        return stub.withDeadlineAfter(CALL_SECONDS, TimeUnit.SECONDS);
    }

    private TRequestHeader header() {
        return RequestHeaders.of(credentials, clock);
    }

    /** Where each chunk of the given files starts in its file, by chunk id. */
    private static Map<String, FileRange> chunkSources(DiskNames names, List<TFileMetadata> files) {
        Map<String, FileRange> sources = new LinkedHashMap<>();
        for (TFileMetadata f : files) {
            if (f.getEntryType() != EEntryType.E_ENTRY_TYPE_FILE) {
                continue;
            }
            Path file = names.path(relativePath(f));
            long offset = 0;
            for (TFileChunkMetadata c : f.getChunksList()) {
                sources.putIfAbsent(c.getId(), new FileRange(file, offset, (int) c.getLength()));
                offset += c.getLength();
            }
        }
        return sources;
    }

    private static byte[] read(FileRange s) throws IOException {
        byte[] bytes = new byte[s.length()];
        try (RandomAccessFile in = new RandomAccessFile(s.file().toFile(), "r")) {
            if (in.length() < s.offset() + s.length()) {
                return new byte[0];
            }
            in.seek(s.offset());
            in.readFully(bytes);
        }
        return bytes;
    }

    private static TMetadata readManifest(Path file) throws IOException {
        byte[] bytes = AtomicFiles.readOrEmpty(file);
        return bytes.length == 0 ? TMetadata.getDefaultInstance() : TMetadata.parseFrom(bytes);
    }

    private static Map<String, TFileMetadata> byPath(TMetadata manifest) {
        Map<String, TFileMetadata> map = new HashMap<>();
        for (TFileMetadata f : manifest.getFilesList()) {
            map.put(relativePath(f), f);
        }
        return map;
    }

    /** The entry's path from the folder root, with {@code /} between parts. */
    static String relativePath(TFileMetadata f) {
        return f.getFolderPath().isEmpty() ? f.getNameWithExtension()
                : f.getFolderPath() + "/" + f.getNameWithExtension();
    }
}
