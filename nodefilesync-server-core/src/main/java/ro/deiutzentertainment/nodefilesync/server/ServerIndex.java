package ro.deiutzentertainment.nodefilesync.server;

import com.google.protobuf.InvalidProtocolBufferException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

/**
 * What a share's folder on the server holds right now, cached in {@code index.pb}. The cache
 * is rebuilt by scanning the folder when it is missing or unreadable; the files win over it.
 */
public final class ServerIndex {

    private final ServerState state;

    public ServerIndex(ServerState state) {
        this.state = state;
    }

    /** The cached index, or a fresh scan if there is no readable cache. */
    public TMetadata loadOrRebuild(String folderId) {
        folder(folderId);
        try {
            byte[] bytes = AtomicFiles.readOrEmpty(state.indexFile(folderId));
            if (bytes.length > 0) {
                return TMetadata.parseFrom(bytes);
            }
        } catch (InvalidProtocolBufferException e) {
            return rescan(folderId);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return rescan(folderId);
    }

    /** Scans the share's folder and replaces the cache with the result. */
    public TMetadata rescan(String folderId) {
        TServerFolder folder = folder(folderId);
        TMetadata scanned = new ManifestBuilder(Path.of(folder.getPath())).build();
        TMetadata.Builder b = scanned.toBuilder().clearFiles().setId(folderId);
        scanned.getFilesList().stream()
                .filter(f -> !FolderMarkerFile.isMarkerPath(Coordinator.relativePath(f)))
                .forEach(b::addFiles);
        TMetadata index = b.build();
        try {
            AtomicFiles.writeAtomic(state.indexFile(folderId), index.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return index;
    }

    /** Replaces the cache with what the server has just written to the share's folder. */
    public void save(String folderId, TMetadata index) {
        try {
            AtomicFiles.writeAtomic(state.indexFile(folderId), index.toBuilder().setId(folderId).build().toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private TServerFolder folder(String folderId) {
        return state.folder(folderId).orElseThrow(() -> new IllegalArgumentException("no share with id " + folderId));
    }
}
