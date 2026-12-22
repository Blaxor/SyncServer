package ro.deiutzentertainment.nodefilesync.server;

import java.time.Clock;
import java.time.Duration;
import java.util.Set;

/**
 * Ends a share for every device: the share's id is retired and its manifest, device records and waiting
 * chunks are removed. The files stay where they are.
 */
public final class ShareRetirer {

    private final ServerState state;
    private final Coordinator coordinator;
    private final ChunkStore chunks;
    private final Clock clock;

    public ShareRetirer(ServerState state, Coordinator coordinator, ChunkStore chunks, Clock clock) {
        this.state = state;
        this.coordinator = coordinator;
        this.chunks = chunks;
        this.clock = clock;
    }

    /**
     * @return false, with nothing changed, while the share is being moved or when there is no such share
     */
    public boolean retire(String folderId) {
        if (state.folder(folderId).isEmpty() || !coordinator.retire(folderId, clock.millis())) {
            return false;
        }
        chunks.prune(folderId, Set.of(), Duration.ZERO);
        return true;
    }
}
