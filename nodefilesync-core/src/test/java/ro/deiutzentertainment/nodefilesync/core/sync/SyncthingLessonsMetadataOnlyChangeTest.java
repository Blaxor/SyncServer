package ro.deiutzentertainment.nodefilesync.core.sync;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SyncthingLessonsMetadataOnlyChangeTest {

    private final ChangeDetector detector = new ChangeDetector();

    @Test
    void sameHashWithDifferentTimeOnBothSidesTransfersNothing() {
        byte[] hash = {1, 2, 3};
        FileSnapshot local = new FileSnapshot(hash.clone(), 1_000);
        FileSnapshot remote = new FileSnapshot(hash.clone(), 9_000);

        assertEquals(SyncAction.NONE, detector.decide(local, remote, Optional.of(new FileSnapshot(hash.clone(), 500))));
    }

    @Test
    void touchedFileWithSameContentSinceLastSyncIsNotATransfer() {
        byte[] hash = {7, 7};
        FileSnapshot touched = new FileSnapshot(hash.clone(), 50_000);
        FileSnapshot remote = new FileSnapshot(hash.clone(), 1_000);

        assertEquals(SyncAction.NONE, detector.decide(touched, remote, Optional.of(new FileSnapshot(hash.clone(), 1_000))));
    }
}
