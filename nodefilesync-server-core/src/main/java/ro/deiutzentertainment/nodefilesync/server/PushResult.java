package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.manifest.RefusedEntry;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.util.List;

/**
 * The answer to a manifest push.
 *
 * @param newVersion      the folder version after an accepted push
 * @param currentManifest the server's manifest, sent back on a stale base
 * @param missingChunkIds chunks the push needs that the server does not hold
 * @param refusedEntries  entries left out of an accepted push, and why
 */
public record PushResult(Outcome outcome, long newVersion, TMetadata currentManifest,
                         List<String> missingChunkIds, List<RefusedEntry> refusedEntries) {

    public enum Outcome {
        ACCEPTED,
        STALE_BASE,
        MISSING_CHUNKS,
        UNKNOWN_FOLDER,
        WRONG_CHUNKER_VERSION,
        RETRY_LATER
    }

    static PushResult accepted(long version, List<RefusedEntry> refused) {
        return new PushResult(Outcome.ACCEPTED, version, null, List.of(), List.copyOf(refused));
    }

    static PushResult staleBase(TMetadata current) {
        return new PushResult(Outcome.STALE_BASE, current.getVersion(), current, List.of(), List.of());
    }

    static PushResult missingChunks(List<String> ids) {
        return new PushResult(Outcome.MISSING_CHUNKS, 0, null, List.copyOf(ids), List.of());
    }

    static PushResult of(Outcome outcome) {
        return new PushResult(outcome, 0, null, List.of(), List.of());
    }
}
