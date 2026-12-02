package ro.deiutzentertainment.nodefilesync.server;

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

    private final ServerState state;
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final Set<String> moving = ConcurrentHashMap.newKeySet();

    public Coordinator(ServerState state) {
        this.state = state;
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
     * Applies a device's manifest on top of the share's current one.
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
                currentByFold.put(fold(p), p);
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
            return PushResult.accepted(version, refused);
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
