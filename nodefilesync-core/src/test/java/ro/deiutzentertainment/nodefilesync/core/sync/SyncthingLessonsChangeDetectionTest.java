package ro.deiutzentertainment.nodefilesync.core.sync;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SyncthingLessonsChangeDetectionTest {

    private final ChangeDetector detector = new ChangeDetector();

    private static FileSnapshot snap(int hashByte, long mtime) {
        return new FileSnapshot(new byte[]{(byte) hashByte, 1, 2, 3}, mtime);
    }

    @Test
    void mtimeShiftedByAnHourWithSameHashIsNotAChange() {
        FileSnapshot synced = snap(1, 1_700_000_000_000L);
        FileSnapshot shifted = snap(1, 1_700_000_000_000L + 3_600_000L);
        assertEquals(SyncAction.NONE, detector.decide(shifted, synced, Optional.of(synced)));
        assertEquals(SyncAction.NONE, detector.decide(synced, shifted, Optional.of(synced)));
    }

    @Test
    void sameSizeEditWithPreservedMtimeIsStillAChange() {
        FileSnapshot synced = snap(1, 1_700_000_000_000L);
        FileSnapshot edited = snap(2, 1_700_000_000_000L);
        assertEquals(SyncAction.UPLOAD, detector.decide(edited, synced, Optional.of(synced)));
        assertEquals(SyncAction.DOWNLOAD, detector.decide(synced, edited, Optional.of(synced)));
    }

    @Test
    void restoredCopyWithOldMtimeAndNewContentCountsAsChanged() {
        FileSnapshot synced = snap(1, 1_700_000_000_000L);
        FileSnapshot restored = snap(9, 1_000_000_000_000L);
        assertEquals(SyncAction.UPLOAD, detector.decide(restored, synced, Optional.of(synced)));
    }

    @Test
    void bothSidesWithIdenticalContentNeedNoTransferWhateverTheirMtimes() {
        FileSnapshot synced = snap(1, 1_000L);
        FileSnapshot local = snap(5, 2_000L);
        FileSnapshot remote = snap(5, 9_000L);
        assertEquals(SyncAction.NONE, detector.decide(local, remote, Optional.of(synced)));
        assertEquals(SyncAction.NONE, detector.decide(local, remote, Optional.empty()));
    }
}
