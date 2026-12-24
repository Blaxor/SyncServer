package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.manifest.DeletedVersion;
import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.core.name.WindowsNameValidator;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceApplied;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFolderDevices;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Keeps one version number and one manifest per share. A push is accepted only from the
 * current version, so of two pushes from the same base exactly one wins and the other is
 * told to merge with the newer manifest first.
 */
public final class Coordinator {

    /** Orders relative paths by their UTF-8 bytes. */
    static final Comparator<String> BYTE_ORDER = (a, b) -> {
        byte[] ba = a.getBytes(StandardCharsets.UTF_8);
        byte[] bb = b.getBytes(StandardCharsets.UTF_8);
        int len = Math.min(ba.length, bb.length);
        for (int i = 0; i < len; i++) {
            int cmp = (ba[i] & 0xFF) - (bb[i] & 0xFF);
            if (cmp != 0) {
                return cmp;
            }
        }
        return ba.length - bb.length;
    };

    /** A member that has not been heard from for this long while a deletion note waits for it is alerted. */
    static final long LAG_ALERT_MILLIS = 5 * 60_000L;

    private final ServerState state;
    private final Predicate<String> enrolled;
    private final AlertLog alerts;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final Set<String> moving = ConcurrentHashMap.newKeySet();
    private final Set<String> alertedLagging = ConcurrentHashMap.newKeySet();

    public Coordinator(ServerState state) {
        this(state, id -> true, new AlertLog());
    }

    /**
     * @param enrolled whether a device still exists; a removed device no longer holds deletion notes back
     * @param alerts   where a device that lags behind a deletion note is reported
     */
    public Coordinator(ServerState state, Predicate<String> enrolled, AlertLog alerts) {
        this.state = state;
        this.enrolled = enrolled;
        this.alerts = alerts;
    }

    /** The entry's path relative to the share root, with '/' between components. */
    public static String relativePath(TFileMetadata f) {
        String folder = f.getFolderPath();
        while (folder.endsWith("/")) {
            folder = folder.substring(0, folder.length() - 1);
        }
        return folder.isEmpty() ? f.getNameWithExtension() : folder + "/" + f.getNameWithExtension();
    }

    public long currentVersion(String folderId) {
        return state.manifest(folderId).getVersion();
    }

    /**
     * Applies a device's manifest on top of the share's current one. Deletions apply before additions, so
     * an entry can be deleted and created again at the same path, or under a name that differs only in case.
     *
     * @param baseVersion the version the device's manifest was built from
     * @param hasChunk    whether the server already holds a chunk, by id
     */
    public PushResult push(String folderId, String deviceId, long baseVersion, TMetadata proposed,
                           Predicate<String> hasChunk) {
        if (state.folder(folderId).isEmpty()) {
            return PushResult.of(PushResult.Outcome.UNKNOWN_FOLDER);
        }
        synchronized (lock(folderId)) {
            if (moving.contains(folderId)) {
                return PushResult.of(PushResult.Outcome.RETRY_LATER);
            }
            TMetadata current = state.manifest(folderId);
            if (proposed.getChunkerVersion() != current.getChunkerVersion()) {
                return PushResult.of(PushResult.Outcome.WRONG_CHUNKER_VERSION);
            }
            if (baseVersion != current.getVersion()) {
                return PushResult.staleBase(current);
            }

            Map<String, TFileMetadata> merged = new TreeMap<>(BYTE_ORDER);
            Map<String, String> currentByFold = new HashMap<>();
            for (TFileMetadata f : current.getFilesList()) {
                String p = relativePath(f);
                merged.put(p, f);
                if (!f.getDeleted()) {
                    currentByFold.put(fold(p), p);
                }
            }

            List<TFileMetadata> entries = new ArrayList<>(proposed.getFilesList());
            entries.sort((a, b) -> BYTE_ORDER.compare(relativePath(a), relativePath(b)));
            List<RefusedEntry> refused = new ArrayList<>();
            List<String> refusedPaths = new ArrayList<>();
            Map<String, String> acceptedByFold = new HashMap<>();
            Set<String> missing = new LinkedHashSet<>();
            boolean changed = false;

            for (TFileMetadata e : entries) {
                String p = relativePath(e);
                if (e.getDeleted()) {
                    TFileMetadata note = deletionNote(merged.get(p), e, deviceId, current.getVersion() + 1);
                    if (note != null) {
                        merged.put(p, note);
                        currentByFold.remove(fold(p), p);
                        changed = true;
                    }
                }
            }
            for (TFileMetadata e : entries) {
                String p = relativePath(e);
                if (e.getDeleted()) {
                    continue;
                }
                String reason = refusal(p, refusedPaths, currentByFold, acceptedByFold);
                if (reason != null) {
                    refused.add(new RefusedEntry(p, reason));
                    refusedPaths.add(p);
                    continue;
                }
                acceptedByFold.put(fold(p), p);
                if (e.equals(merged.get(p))) {
                    continue;
                }
                changed = true;
                merged.put(p, e);
                if (e.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE) {
                    for (TFileChunkMetadata c : e.getChunksList()) {
                        if (!hasChunk.test(c.getId())) {
                            missing.add(c.getId());
                        }
                    }
                }
            }
            if (!missing.isEmpty()) {
                return PushResult.missingChunks(new ArrayList<>(missing));
            }

            long version = current.getVersion();
            if (changed) {
                version++;
                state.putManifest(folderId, TMetadata.newBuilder()
                        .setId(folderId)
                        .setVersion(version)
                        .setChunkerVersion(current.getChunkerVersion())
                        .addAllFiles(merged.values())
                        .build());
            }
            recordApplied(folderId, deviceId, version);
            pruneNotes(folderId);
            return PushResult.accepted(version, refused);
        }
    }

    /**
     * The note that replaces the entry, or null when the delete does not apply: the path is unknown,
     * already deleted, or holds a version other than the one the device deleted (an edit is kept).
     */
    private static TFileMetadata deletionNote(TFileMetadata current, TFileMetadata deleted, String deviceId,
                                              long version) {
        if (current == null || current.getDeleted() || !DeletedVersion.matches(current, deleted)) {
            return null;
        }
        return current.toBuilder().clearId().clearChunks().clearModifiedTimeMillis().setDeleted(true)
                .setDeletedBy(deviceId).setDeletedInVersion(version).build();
    }

    /** What a device's report of its own state led to. */
    public enum StateCheck { OK, LOST_STATE }

    /**
     * Records the folder version a device says its own state holds, the first time a device asks for a
     * share's manifest in a sync. A device reporting an older version than it reported before has lost
     * its state and is refused, unless it is rejoining into an empty folder, which starts it afresh.
     */
    public StateCheck reportState(String folderId, String deviceId, long reportedVersion, boolean rejoining) {
        if (state.folder(folderId).isEmpty()) {
            return StateCheck.OK;
        }
        synchronized (lock(folderId)) {
            TFolderDevices.Builder b = TFolderDevices.newBuilder();
            long now = System.currentTimeMillis();
            boolean found = false;
            for (TDeviceApplied d : state.devices(folderId).getDevicesList()) {
                if (!d.getDeviceId().equals(deviceId)) {
                    b.addDevices(d);
                    continue;
                }
                found = true;
                if (rejoining) {
                    b.addDevices(d.toBuilder().setAppliedVersion(reportedVersion).setReportedVersion(reportedVersion)
                            .setLastSeenMillis(now));
                } else if (reportedVersion < d.getReportedVersion()) {
                    return StateCheck.LOST_STATE;
                } else {
                    b.addDevices(d.toBuilder().setAppliedVersion(Math.max(d.getAppliedVersion(), reportedVersion))
                            .setReportedVersion(reportedVersion).setLastSeenMillis(now));
                }
            }
            if (!found) {
                b.addDevices(TDeviceApplied.newBuilder().setDeviceId(deviceId).setAppliedVersion(reportedVersion)
                        .setReportedVersion(reportedVersion).setLastSeenMillis(now));
            }
            state.putDevices(folderId, b.build());
            pruneNotes(folderId);
            return StateCheck.OK;
        }
    }

    /** Whether the device joined the share and is still enrolled. */
    public boolean isMember(String folderId, String deviceId) {
        return enrolled.test(deviceId) && state.devices(folderId).getDevicesList().stream()
                .anyMatch(d -> d.getDeviceId().equals(deviceId));
    }

    /** For each member behind a deletion note, how many notes it has not applied yet. */
    public Map<String, Integer> notesWaiting(String folderId) {
        synchronized (lock(folderId)) {
            Map<String, Integer> waiting = new TreeMap<>();
            TMetadata manifest = state.manifest(folderId);
            for (TDeviceApplied d : state.devices(folderId).getDevicesList()) {
                if (!enrolled.test(d.getDeviceId())) {
                    continue;
                }
                int count = (int) manifest.getFilesList().stream()
                        .filter(f -> f.getDeleted() && f.getDeletedInVersion() > d.getAppliedVersion()).count();
                if (count > 0) {
                    waiting.put(d.getDeviceId(), count);
                }
            }
            return waiting;
        }
    }

    /** Lets go of the deletion notes that a removed device was holding back, in every share. */
    public void releaseNotes() {
        for (var folder : state.folders()) {
            synchronized (lock(folder.getFolderId())) {
                pruneNotes(folder.getFolderId());
            }
        }
    }

    /**
     * Drops each deletion note every member has applied. Members are the enrolled devices that joined
     * the share. A member that is behind and has been silent for a while is alerted once.
     */
    private void pruneNotes(String folderId) {
        TMetadata manifest = state.manifest(folderId);
        if (manifest.getFilesList().stream().noneMatch(TFileMetadata::getDeleted)) {
            return;
        }
        long now = System.currentTimeMillis();
        long oldestApplied = Long.MAX_VALUE;
        for (TDeviceApplied d : state.devices(folderId).getDevicesList()) {
            String key = folderId + "/" + d.getDeviceId();
            if (!enrolled.test(d.getDeviceId())) {
                alertedLagging.remove(key);
                continue;
            }
            oldestApplied = Math.min(oldestApplied, d.getAppliedVersion());
            boolean behind = manifest.getFilesList().stream()
                    .anyMatch(f -> f.getDeleted() && f.getDeletedInVersion() > d.getAppliedVersion());
            if (!behind) {
                alertedLagging.remove(key);
            } else if (now - d.getLastSeenMillis() >= LAG_ALERT_MILLIS && alertedLagging.add(key)) {
                alerts.add("Device " + d.getDeviceId() + " lags behind deletions in share "
                        + state.folder(folderId).map(f -> "'" + f.getName() + "'").orElse(folderId)
                        + "; its deletion notes are kept until it syncs or is removed.");
            }
        }
        long applied = oldestApplied;
        TMetadata.Builder next = manifest.toBuilder().clearFiles();
        boolean dropped = false;
        for (TFileMetadata f : manifest.getFilesList()) {
            if (f.getDeleted() && f.getDeletedInVersion() <= applied) {
                dropped = true;
            } else {
                next.addFiles(f);
            }
        }
        if (dropped) {
            state.putManifest(folderId, next.build());
        }
    }

    /**
     * Drops the device from the share's members, so deletion notes no longer wait for it and the notes it
     * was holding back are released. Nothing happens for a share that is unknown or ended.
     */
    public void leave(String folderId, String deviceId) {
        if (state.folder(folderId).isEmpty()) {
            return;
        }
        synchronized (lock(folderId)) {
            TFolderDevices.Builder b = TFolderDevices.newBuilder();
            for (TDeviceApplied d : state.devices(folderId).getDevicesList()) {
                if (!d.getDeviceId().equals(deviceId)) {
                    b.addDevices(d);
                }
            }
            state.putDevices(folderId, b.build());
            alertedLagging.remove(folderId + "/" + deviceId);
            pruneNotes(folderId);
        }
    }

    /** Ends the share. False, with nothing changed, while the share is being moved. */
    public boolean retire(String folderId, long nowMillis) {
        synchronized (lock(folderId)) {
            if (moving.contains(folderId)) {
                return false;
            }
            state.retire(folderId, nowMillis);
            return true;
        }
    }

    /** Marks the share as moving so pushes get retry-later. False if a move already runs. */
    public boolean beginMove(String folderId) {
        synchronized (lock(folderId)) {
            return moving.add(folderId);
        }
    }

    public void endMove(String folderId) {
        moving.remove(folderId);
    }

    /** While true, pushes are refused and the share's files must not be changed. */
    public boolean isMoving(String folderId) {
        return moving.contains(folderId);
    }

    private Object lock(String folderId) {
        return locks.computeIfAbsent(folderId, k -> new Object());
    }

    private static String refusal(String path, List<String> refusedPaths,
                                  Map<String, String> currentByFold, Map<String, String> acceptedByFold) {
        for (String r : refusedPaths) {
            if (path.startsWith(r + "/")) {
                return "inside the refused folder '" + r + "'";
            }
        }
        for (String component : path.split("/")) {
            String reason = WindowsNameValidator.validate(component);
            if (reason != null) {
                return "'" + component + "' " + reason;
            }
        }
        String f = fold(path);
        String synced = currentByFold.get(f);
        if (synced != null && !synced.equals(path)) {
            return "differs only in case from '" + synced + "', which is already synced";
        }
        String other = acceptedByFold.get(f);
        if (other != null && !other.equals(path)
                && WindowsNameValidator.pickCaseClashWinner(other, false, path, false).equals(other)) {
            return "differs only in case from '" + other + "'";
        }
        return null;
    }

    private static String fold(String path) {
        StringBuilder sb = new StringBuilder();
        for (String component : path.split("/")) {
            if (!sb.isEmpty()) {
                sb.append('/');
            }
            sb.append(WindowsNameValidator.caseFold(component));
        }
        return sb.toString();
    }

    private void recordApplied(String folderId, String deviceId, long version) {
        TFolderDevices.Builder b = TFolderDevices.newBuilder();
        boolean found = false;
        for (TDeviceApplied d : state.devices(folderId).getDevicesList()) {
            if (d.getDeviceId().equals(deviceId)) {
                b.addDevices(d.toBuilder().setAppliedVersion(version).setLastSeenMillis(System.currentTimeMillis()));
                found = true;
            } else {
                b.addDevices(d);
            }
        }
        if (!found) {
            b.addDevices(TDeviceApplied.newBuilder().setDeviceId(deviceId).setAppliedVersion(version)
                    .setLastSeenMillis(System.currentTimeMillis()));
        }
        state.putDevices(folderId, b.build());
    }
}
