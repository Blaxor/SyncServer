package ro.deiutzentertainment.nodefilesync.server;

import com.google.protobuf.ByteString;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.nio.charset.StandardCharsets;

/** Builds small manifests for tests. */
final class TestManifests {

    private TestManifests() {
    }

    /** A file entry at {@code path} (relative, '/'-separated) holding one chunk named {@code chunkId}. */
    static TFileMetadata file(String path, String chunkId) {
        int slash = path.lastIndexOf('/');
        String folder = slash < 0 ? "" : path.substring(0, slash);
        String name = slash < 0 ? path : path.substring(slash + 1);
        return TFileMetadata.newBuilder()
                .setFolderPath(folder)
                .setNameWithExtension(name)
                .setEntryType(EEntryType.E_ENTRY_TYPE_FILE)
                .setSize(4)
                .setCheckSum(ByteString.copyFrom(chunkId, StandardCharsets.UTF_8))
                .addChunks(TFileChunkMetadata.newBuilder().setId(chunkId).setLength(4))
                .build();
    }

    static TFileMetadata dir(String path) {
        int slash = path.lastIndexOf('/');
        String folder = slash < 0 ? "" : path.substring(0, slash);
        String name = slash < 0 ? path : path.substring(slash + 1);
        return TFileMetadata.newBuilder()
                .setFolderPath(folder)
                .setNameWithExtension(name)
                .setEntryType(EEntryType.E_ENTRY_TYPE_DIRECTORY)
                .build();
    }

    static TMetadata manifest(TFileMetadata... entries) {
        TMetadata.Builder b = TMetadata.newBuilder().setChunkerVersion(ChunkerVersion.current().id());
        for (TFileMetadata e : entries) {
            b.addFiles(e);
        }
        return b.build();
    }
}
