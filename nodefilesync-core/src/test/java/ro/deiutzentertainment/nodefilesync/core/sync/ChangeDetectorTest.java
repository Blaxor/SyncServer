package ro.deiutzentertainment.nodefilesync.core.sync;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChangeDetectorTest {

    private final ChangeDetector detector = new ChangeDetector();

    private static FileSnapshot of(String content, long mtime) {
        return new FileSnapshot(content.getBytes(StandardCharsets.UTF_8), mtime);
    }

    @Test
    void bothSidesAlreadyMatchWithNoPriorSyncIsNone() {
        FileSnapshot local = of("new content", 1000);
        FileSnapshot remote = of("new content", 1000);
        // Remote reports the same content the local side is about to send -- but it was never
        // synced before, so from this device's point of view it's simply a new local file.
        SyncAction action = detector.decide(local, remote, Optional.empty());
        assertEquals(SyncAction.NONE, action);
    }

    @Test
    void unchangedFileOnBothSidesIsNone() {
        FileSnapshot lastSynced = of("same", 500);
        SyncAction action = detector.decide(of("same", 500), of("same", 500), Optional.of(lastSynced));
        assertEquals(SyncAction.NONE, action);
    }

    @Test
    void onlyLocalChangedIsUpload() {
        FileSnapshot lastSynced = of("original", 500);
        SyncAction action = detector.decide(of("edited locally", 900), of("original", 500), Optional.of(lastSynced));
        assertEquals(SyncAction.UPLOAD, action);
    }

    @Test
    void onlyRemoteChangedIsDownload() {
        FileSnapshot lastSynced = of("original", 500);
        SyncAction action = detector.decide(of("original", 500), of("edited remotely", 900), Optional.of(lastSynced));
        assertEquals(SyncAction.DOWNLOAD, action);
    }

    @Test
    void localChangeWithOldTimestampStillCountsAsChange() {
        // A file copied in with an old mtime (e.g. from a backup) still has a different hash
        // from what was last synced, so it must still be detected as a local change.
        FileSnapshot lastSynced = of("original", 1_000_000);
        SyncAction action = detector.decide(of("restored old copy", 1), of("original", 1_000_000), Optional.of(lastSynced));
        assertEquals(SyncAction.UPLOAD, action);
    }

    @Test
    void bothChangedToSameContentIsNone() {
        FileSnapshot lastSynced = of("original", 500);
        SyncAction action = detector.decide(of("converged", 900), of("converged", 700), Optional.of(lastSynced));
        assertEquals(SyncAction.NONE, action);
    }

    @Test
    void bothChangedNewestLocalWins() {
        FileSnapshot lastSynced = of("original", 500);
        SyncAction action = detector.decide(of("local edit", 900), of("remote edit", 700), Optional.of(lastSynced));
        assertEquals(SyncAction.UPLOAD, action);
    }

    @Test
    void bothChangedNewestRemoteWins() {
        FileSnapshot lastSynced = of("original", 500);
        SyncAction action = detector.decide(of("local edit", 700), of("remote edit", 900), Optional.of(lastSynced));
        assertEquals(SyncAction.DOWNLOAD, action);
    }

    @Test
    void bothChangedTieKeepsLocal() {
        FileSnapshot lastSynced = of("original", 500);
        SyncAction action = detector.decide(of("local edit", 900), of("remote edit", 900), Optional.of(lastSynced));
        assertEquals(SyncAction.UPLOAD, action);
    }
}
