package ro.deiutzentertainment.nodefilesync.core.chunk;

import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hash -> (file, offset, length) index built from a manifest. No chunk store is kept
 * (design doc §3): this index only says where a chunk's bytes currently live inside the
 * real files on disk, computed from the manifest's per-file chunk lists plus each chunk's
 * length (the offset of a chunk is the running sum of the lengths of the chunks before it
 * in the same file -- not stored in the manifest, to stay compact).
 *
 * <p>The same chunk hash can live in more than one file (or more than once in the same
 * file), so each hash maps to a list of locations.
 */
public final class ChunkIndex {

    /** One place a chunk's bytes can be read from.
     *
     * @param folderPath path of the file holding this chunk, relative to the folder root
     *                   (matches {@code TFileMetadata.folder_path} + {@code name_with_extension})
     * @param offset     byte offset of the chunk within that file
     * @param length     chunk length in bytes
     */
    public record Location(String folderPath, long offset, long length) {
    }

    private final Map<String, List<Location>> byHash = new LinkedHashMap<>();
    private final int chunkerVersionId;

    private ChunkIndex(int chunkerVersionId) {
        this.chunkerVersionId = chunkerVersionId;
    }

    /** Builds an index from a manifest. Refuses a manifest whose chunker version does not
     * match {@code expectedVersion} (design doc §3: "a different chunker version is
     * refused"), rather than trying to interpret chunk boundaries it was not built with. */
    public static ChunkIndex build(TMetadata manifest, ChunkerVersion expectedVersion) {
        if (manifest.getChunkerVersion() != expectedVersion.id()) {
            throw new ChunkerVersionMismatchException(expectedVersion.id(), manifest.getChunkerVersion());
        }
        ChunkIndex index = new ChunkIndex(manifest.getChunkerVersion());
        for (TFileMetadata file : manifest.getFilesList()) {
            String path = filePath(file);
            long offset = 0;
            for (TFileChunkMetadata chunkRef : file.getChunksList()) {
                index.byHash.computeIfAbsent(chunkRef.getId(), k -> new ArrayList<>())
                        .add(new Location(path, offset, chunkRef.getLength()));
                offset += chunkRef.getLength();
            }
        }
        return index;
    }

    private static String filePath(TFileMetadata file) {
        String folder = file.getFolderPath();
        if (folder.isEmpty()) {
            return file.getNameWithExtension();
        }
        return folder.endsWith("/") ? folder + file.getNameWithExtension()
                : folder + "/" + file.getNameWithExtension();
    }

    /** All known locations of a chunk by its hex id, or an empty list if this index has
     * never seen that hash. */
    public List<Location> locate(String chunkHexId) {
        return Collections.unmodifiableList(byHash.getOrDefault(chunkHexId, List.of()));
    }

    public boolean contains(String chunkHexId) {
        return byHash.containsKey(chunkHexId);
    }

    public int chunkerVersionId() {
        return chunkerVersionId;
    }

    public int size() {
        return byHash.size();
    }
}
