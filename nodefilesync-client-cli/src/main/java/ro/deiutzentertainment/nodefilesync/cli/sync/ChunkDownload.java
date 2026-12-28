package ro.deiutzentertainment.nodefilesync.cli.sync;

import ro.deiutzentertainment.nodefilesync.cli.peer.PeerSources;
import ro.deiutzentertainment.nodefilesync.core.apply.FileAssembler;
import ro.deiutzentertainment.nodefilesync.core.peer.ChunkSource;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;
import ro.deiutzentertainment.nodefilesync.core.peer.SwarmDownload;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Brings the chunks of files to download into the files' temporary folders. A chunk this device already has is
 * copied; the others come from the server and the other devices at the same time. The chunks can be given to
 * other devices as soon as they are here.
 */
final class ChunkDownload implements AutoCloseable {

    /** A file to download: its temporary folder and its chunks. */
    record WantedFile(Path tempDir, List<TFileChunkMetadata> chunks) {
    }

    private final FileAssembler assembler;
    private final HeldChunks held;
    private final ChunkSource server;
    private final Supplier<PeerSources> findPeers;
    /** Both are created when the first chunk is missing, so a sync without downloads asks for no devices. */
    private PeerSources peers;
    private SwarmDownload swarm;

    ChunkDownload(FileAssembler assembler, HeldChunks held, ChunkSource server, Supplier<PeerSources> findPeers) {
        this.assembler = assembler;
        this.held = held;
        this.server = server;
        this.findPeers = findPeers;
    }

    /** Brings the files' chunks here. A chunk that no source could give stays missing. */
    void fetch(List<WantedFile> files) throws IOException {
        Map<String, List<Path>> missing = new LinkedHashMap<>();
        for (WantedFile file : files) {
            Map<String, Path> staged = FileAssembler.stagedChunks(file.tempDir());
            staged.forEach(held::addStaged);
            file.chunks().stream().map(TFileChunkMetadata::getId).distinct().filter(id -> !staged.containsKey(id))
                    .forEach(id -> missing.computeIfAbsent(id, i -> new ArrayList<>()).add(file.tempDir()));
        }
        for (String id : List.copyOf(missing.keySet())) {
            Optional<byte[]> here = held.read(id);
            if (here.isPresent()) {
                stage(missing.remove(id), id, here.get());
            }
        }
        if (!missing.isEmpty()) {
            swarm().run(missing.keySet(), (id, bytes) -> stage(missing.get(id), id, bytes));
        }
    }

    private void stage(List<Path> tempDirs, String id, byte[] bytes) throws IOException {
        for (Path dir : tempDirs) {
            held.addStaged(id, assembler.stage(dir, id, bytes));
        }
    }

    private SwarmDownload swarm() {
        if (swarm == null) {
            peers = findPeers.get();
            List<ChunkSource> sources = new ArrayList<>(peers.sources());
            sources.add(server);
            swarm = new SwarmDownload(sources, SwarmDownload.Limits.DEFAULT);
        }
        return swarm;
    }

    /** The names of the devices that are no longer asked because they could not be reached or kept failing. */
    List<String> skippedDevices() {
        return swarm == null ? List.of()
                : swarm.skipped().stream().filter(name -> !name.equals(server.name())).toList();
    }

    @Override
    public void close() {
        if (peers != null) {
            peers.close();
        }
    }
}
