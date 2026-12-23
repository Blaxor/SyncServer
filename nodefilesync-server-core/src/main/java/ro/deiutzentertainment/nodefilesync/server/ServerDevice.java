package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.manifest.HashMemory;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.core.manifest.UnreadableRootException;
import ro.deiutzentertainment.nodefilesync.core.sync.ChangeDetector;
import ro.deiutzentertainment.nodefilesync.core.sync.FileSnapshot;
import ro.deiutzentertainment.nodefilesync.core.sync.SyncAction;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The server as a device of its own shares. It compares what a share's folder holds with what the server last
 * wrote there (the share index) and sends the difference through the coordinator like any device's push: a new
 * or edited file is sent, a file that is gone is sent as a deletion once it has been held back for a while, and
 * a file changed both here and by a device goes to the newer one. What the server wrote itself, from device
 * pushes, matches the index, so it is never taken for an edit. Nothing is deleted when the folder or its marker
 * is missing, and an entry that could not be read, or that sits under one, is left alone.
 */
public final class ServerDevice {

    /** The id the server's own changes are recorded under; no enrolled device has it. */
    public static final String ID = "server";

    private static final int ATTEMPTS = 3;

    /**
     * What one look at a share found and did.
     *
     * @param sent             entries sent to the devices (new or edited)
     * @param deleted          deletions sent
     * @param held             deletions found and held back; look again after the hold
     * @param notReady         files that were locked or still changing
     * @param refused          entries the share does not take, and why
     * @param deletionsStopped why deletions were not sent, or empty
     * @param problem          why nothing was done (folder missing or unreadable, share moving), with its code, or empty
     */
    public record Outcome(int sent, int deleted, int held, List<String> notReady, List<RefusedEntry> refused,
                          String deletionsStopped, String problem) {

        /** An outcome in which nothing was sent because of the problem. */
        public static Outcome problem(ErrorCode code, String text) {
            return new Outcome(0, 0, 0, List.of(), List.of(), "", code.in(text));
        }
    }

    private final ServerState state;
    private final ServerIndex index;
    private final ShareWriter writer;
    private final Coordinator coordinator;
    private final ChangeDetector detector = new ChangeDetector();
    private final HashMemory hashes = new HashMemory();
    private final Map<String, Set<String>> held = new ConcurrentHashMap<>();

    public ServerDevice(ServerState state, ServerIndex index, ShareWriter writer, Coordinator coordinator) {
        this.state = state;
        this.index = index;
        this.writer = writer;
        this.coordinator = coordinator;
    }

    /** True when the path in the share's folder is still as the server's own write left it. */
    public boolean isOwnWrite(String folderId, String relativePath) {
        return writer.isOwnWrite(folderId, relativePath);
    }

    /**
     * Looks at the share's folder once and sends what changed in it. Deletions found are held back and sent by
     * the next look that still finds them all gone; the caller waits out the hold between the two.
     */
    public Outcome look(String folderId) {
        Optional<TServerFolder> folder = state.folder(folderId);
        if (folder.isEmpty()) {
            return Outcome.problem(ErrorCode.SHARE_NOT_FOUND, "the share no longer exists");
        }
        return writer.exclusive(folderId, () -> {
            writer.forgetOwnWrites(folderId);
            Outcome last = Outcome.problem(ErrorCode.SHARE_BEING_MOVED,
                    "the share is being moved; trying again later");
            for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
                if (coordinator.isMoving(folderId)) {
                    return last;
                }
                Outcome outcome = once(folderId, folder.get());
                if (outcome != null) {
                    return outcome;
                }
            }
            return Outcome.problem(ErrorCode.SHARE_KEPT_CHANGING,
                    "devices keep changing the share; trying again later");
        });
    }

    /** The outcome of one look, or null when a device's push got in between and the look must be repeated. */
    private Outcome once(String folderId, TServerFolder folder) {
        Path root = Path.of(folder.getPath()).toAbsolutePath().normalize();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return Outcome.problem(ErrorCode.SHARE_FOLDER_UNREADABLE,
                    "the folder " + root + " is missing or is not a folder; nothing was changed");
        }
        TMetadata manifest = state.manifest(folderId);
        Map<String, TFileMetadata> indexed = Files.exists(state.indexFile(folderId)) || manifest.getFilesCount() > 0
                ? byPath(index.loadOrRebuild(folderId)) : new TreeMap<>(Coordinator.BYTE_ORDER);
        ManifestBuilder builder = new ManifestBuilder(root, ChunkerVersion.current(), new HashSet<>(indexed.keySet()),
                path -> false, hashes);
        TMetadata scanned;
        try {
            scanned = builder.build();
        } catch (UnreadableRootException e) {
            return Outcome.problem(ErrorCode.SHARE_FOLDER_UNREADABLE, e.getMessage());
        }
        Map<String, TFileMetadata> local = new TreeMap<>(Coordinator.BYTE_ORDER);
        for (TFileMetadata f : scanned.getFilesList()) {
            String path = Coordinator.relativePath(f);
            if (!FolderMarkerFile.isMarkerPath(path)) {
                local.put(path, f.toBuilder().setId("").build());
            }
        }
        Set<String> notReady = new TreeSet<>(builder.changingFiles());
        Set<String> blocked = new HashSet<>(notReady);
        List<RefusedEntry> refused = new ArrayList<>();
        for (RefusedEntry r : builder.refusedEntries()) {
            blocked.add(r.relativePath());
            if (r.reason().startsWith("could not be read")) {
                notReady.add(r.relativePath());
            } else {
                refused.add(r);
            }
        }
        blocked.addAll(builder.skippedLinks());

        Map<String, TFileMetadata> live = new HashMap<>();
        for (TFileMetadata f : manifest.getFilesList()) {
            if (!f.getDeleted()) {
                live.put(Coordinator.relativePath(f), f);
            }
        }
        String stopped = deletionsStopped(root, folderId);

        List<TFileMetadata> toSend = new ArrayList<>();
        List<TFileMetadata> toDelete = new ArrayList<>();
        Map<String, TFileMetadata> agreed = new HashMap<>();
        Set<String> paths = new TreeSet<>(Coordinator.BYTE_ORDER);
        paths.addAll(local.keySet());
        paths.addAll(indexed.keySet());
        for (String path : paths) {
            if (isUnder(path, blocked)) {
                continue;
            }
            TFileMetadata s = local.get(path);
            TFileMetadata i = indexed.get(path);
            TFileMetadata m = live.get(path);
            if (s == null) {
                if (i != null && m != null && sameContent(m, i) && stopped.isEmpty()) {
                    toDelete.add(i.toBuilder().clearChunks().setDeleted(true).build());
                }
            } else if (i != null && sameContent(s, i)) {
                agreed.put(path, s);
            } else if (m != null && sameContent(s, m)) {
                agreed.put(path, s);
            } else if (m == null || newer(s, m, i)) {
                toSend.add(s);
            }
        }

        Set<String> deletePaths = new HashSet<>();
        toDelete.forEach(d -> deletePaths.add(Coordinator.relativePath(d)));
        int holding = 0;
        if (!deletePaths.isEmpty() && !held.getOrDefault(folderId, Set.of()).containsAll(deletePaths)) {
            held.put(folderId, deletePaths);
            holding = toDelete.size();
            toDelete.clear();
        } else if (deletePaths.isEmpty()) {
            held.remove(folderId);
        }

        List<TFileMetadata> entries = new ArrayList<>(toDelete);
        entries.addAll(toSend);
        Set<String> refusedPaths = new HashSet<>();
        long version = manifest.getVersion();
        if (!entries.isEmpty()) {
            Set<String> chunks = new HashSet<>();
            toSend.forEach(f -> f.getChunksList().forEach(c -> chunks.add(c.getId())));
            PushResult result = coordinator.push(folderId, ID, manifest.getVersion(), TMetadata.newBuilder()
                    .setId(folderId).setChunkerVersion(manifest.getChunkerVersion()).addAllFiles(entries).build(),
                    chunks::contains);
            switch (result.outcome()) {
                case ACCEPTED -> {
                    version = result.newVersion();
                    result.refusedEntries().forEach(r -> {
                        refused.add(r);
                        refusedPaths.add(r.relativePath());
                    });
                    held.remove(folderId);
                }
                case STALE_BASE -> {
                    return null;
                }
                default -> {
                    return Outcome.problem(ErrorCode.SHARE_CHANGES_NOT_TAKEN,
                            "the share could not take the changes now; trying again later");
                }
            }
        }

        Map<String, TFileMetadata> next = new TreeMap<>(Coordinator.BYTE_ORDER);
        next.putAll(indexed);
        next.putAll(agreed);
        for (TFileMetadata f : toSend) {
            String path = Coordinator.relativePath(f);
            if (!refusedPaths.contains(path)) {
                next.put(path, f);
            }
        }
        toDelete.forEach(d -> next.remove(Coordinator.relativePath(d)));
        if (!entries.isEmpty() || !next.equals(indexed)) {
            index.save(folderId, TMetadata.newBuilder().setId(folderId).setVersion(version)
                    .setChunkerVersion(manifest.getChunkerVersion()).addAllFiles(next.values()).build());
        }
        if (!entries.isEmpty()) {
            writer.materialize(folderId);
        }
        int sent = toSend.size() - (int) toSend.stream()
                .filter(f -> refusedPaths.contains(Coordinator.relativePath(f))).count();
        return new Outcome(sent, toDelete.size(), holding, List.copyOf(notReady), List.copyOf(refused), stopped, "");
    }

    /** Why deletions must not be sent now, or empty: the folder's marker must hold the share's id. */
    private static String deletionsStopped(Path root, String folderId) {
        try {
            if (FolderMarkerFile.read(root).map(folderId::equals).orElse(false)) {
                return "";
            }
        } catch (IOException e) {
            // reported below
        }
        return "the folder marker is missing or holds another folder id; nothing is deleted";
    }

    /** True when the folder's copy wins over the manifest's: newer when both changed since the index. */
    private boolean newer(TFileMetadata s, TFileMetadata m, TFileMetadata i) {
        if (s.getEntryType() != m.getEntryType()) {
            return i == null || sameContent(m, i);
        }
        return detector.decide(snapshot(s), snapshot(m), Optional.ofNullable(i).map(ServerDevice::snapshot))
                == SyncAction.UPLOAD;
    }

    private static boolean isUnder(String path, Set<String> blocked) {
        for (String p = path; !p.isEmpty(); p = p.contains("/") ? p.substring(0, p.lastIndexOf('/')) : "") {
            if (blocked.contains(p)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameContent(TFileMetadata a, TFileMetadata b) {
        return a.getEntryType() == b.getEntryType() && a.getCheckSum().equals(b.getCheckSum())
                && a.getSize() == b.getSize() && a.getExecutable() == b.getExecutable()
                && a.getSymlinkTarget().equals(b.getSymlinkTarget());
    }

    private static FileSnapshot snapshot(TFileMetadata f) {
        String content = f.getEntryType().getNumber() + "|" + HexFormat.of().formatHex(f.getCheckSum().toByteArray())
                + "|" + f.getSize() + "|" + f.getExecutable() + "|" + f.getSymlinkTarget();
        return new FileSnapshot(content.getBytes(StandardCharsets.UTF_8), f.getModifiedTimeMillis());
    }

    private static Map<String, TFileMetadata> byPath(TMetadata manifest) {
        Map<String, TFileMetadata> map = new TreeMap<>(Coordinator.BYTE_ORDER);
        manifest.getFilesList().forEach(f -> map.put(Coordinator.relativePath(f), f));
        return map;
    }
}
