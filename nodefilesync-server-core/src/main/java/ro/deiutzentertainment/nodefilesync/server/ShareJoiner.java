package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.ShareRetired;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Creates a new share on the server, in an empty folder named after it under the files volume. */
public final class ShareJoiner {

    private final ServerState state;
    private final ServerFolderPathRules rules;
    private final AlertLog alerts;

    public ShareJoiner(ServerState state, ServerFolderPathRules rules, AlertLog alerts) {
        this.state = state;
        this.rules = rules;
        this.alerts = alerts;
    }

    /**
     * @param name     the share name the device asked for
     * @param deviceId the device asking, named in any alert
     */
    public synchronized JoinResult join(String name, String deviceId) {
        return join(name, deviceId, UUID.randomUUID().toString());
    }

    /**
     * Creates the share under the id the device chose. If a share with that id already exists
     * it is returned unchanged, so asking twice is safe.
     */
    public synchronized JoinResult join(String name, String deviceId, String folderId) {
        if (!isUuid(folderId)) {
            return refuse(name, deviceId, new Refusal(ErrorCode.SHARE_ID_INVALID,
                    "the folder id '" + folderId + "' is not a valid id"));
        }
        if (state.folder(folderId).isPresent()) {
            return JoinResult.joined(folderId);
        }
        if (state.isRetired(folderId)) {
            return refuse(name, deviceId, new Refusal(ErrorCode.SHARE_ENDED, ShareRetired.DESCRIPTION));
        }
        List<TServerFolder> existing = state.folders();
        Refusal refusal = ShareNameRules.validate(name, existing.stream().map(TServerFolder::getName).toList());
        if (refusal != null) {
            return refuse(name, deviceId, refusal);
        }
        String n = ShareNameRules.normalize(name);
        Path folder = rules.filesMount().resolve(n);
        if (Files.exists(folder, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)) {
            return refuse(n, deviceId, new Refusal(ErrorCode.SERVER_FOLDER_IS_FILE, folder
                    + " already exists and is not a folder; remove it, then share again"));
        }
        if (!ServerFolderPathRules.isEmptyIgnoringLostFound(folder)) {
            return refuse(n, deviceId, new Refusal(ErrorCode.SERVER_FOLDER_NOT_EMPTY, folder
                    + " already exists and is not empty; empty or remove it, then share again"));
        }
        boolean created = !Files.exists(folder, LinkOption.NOFOLLOW_LINKS);
        try {
            Files.createDirectories(folder);
            Refusal pathRefusal = rules.validate(folder, existing.stream().map(f -> Path.of(f.getPath())).toList());
            if (pathRefusal != null) {
                if (created) {
                    Files.deleteIfExists(folder);
                }
                return refuse(n, deviceId, pathRefusal);
            }
            FolderMarkerFile.write(folder, folderId);
            state.putFolder(TServerFolder.newBuilder().setFolderId(folderId).setName(n)
                    .setPath(folder.toString()).build());
            state.putManifest(folderId, state.manifest(folderId));
            return JoinResult.joined(folderId);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** True for a UUID in its canonical lower-case text form. */
    static boolean isUuid(String id) {
        if (id == null) {
            return false;
        }
        try {
            return UUID.fromString(id).toString().equals(id);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private JoinResult refuse(String name, String deviceId, Refusal refusal) {
        alerts.add("Share '" + name + "' from device " + deviceId + " was refused: "
                + refusal.code().in(refusal.reason()));
        return JoinResult.refused(refusal);
    }
}
