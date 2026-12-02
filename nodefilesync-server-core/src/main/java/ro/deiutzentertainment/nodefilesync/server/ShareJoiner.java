package ro.deiutzentertainment.nodefilesync.server;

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
        List<TServerFolder> existing = state.folders();
        String reason = ShareNameRules.validate(name, existing.stream().map(TServerFolder::getName).toList());
        if (reason != null) {
            return refuse(name, deviceId, reason);
        }
        String n = ShareNameRules.normalize(name);
        Path folder = rules.filesMount().resolve(n);
        if (!ServerFolderPathRules.isEmptyIgnoringLostFound(folder)) {
            return refuse(n, deviceId, folder + " already exists and is not empty;"
                    + " empty or remove it, then share again");
        }
        boolean created = !Files.exists(folder, LinkOption.NOFOLLOW_LINKS);
        try {
            Files.createDirectories(folder);
            String pathReason = rules.validate(folder, existing.stream().map(f -> Path.of(f.getPath())).toList());
            if (pathReason != null) {
                if (created) {
                    Files.deleteIfExists(folder);
                }
                return refuse(n, deviceId, pathReason);
            }
            String folderId = UUID.randomUUID().toString();
            FolderMarkerFile.write(folder, folderId);
            state.putFolder(TServerFolder.newBuilder().setFolderId(folderId).setName(n)
                    .setPath(folder.toString()).build());
            state.putManifest(folderId, state.manifest(folderId));
            return JoinResult.joined(folderId);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private JoinResult refuse(String name, String deviceId, String reason) {
        alerts.add("Share '" + name + "' from device " + deviceId + " was refused: " + reason);
        return JoinResult.refused(reason);
    }
}
