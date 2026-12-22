package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.FolderSchedule;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When a folder needs a sync or a version check: send delay, check interval, rescan and retries. */
class FolderScheduleTest {

    private static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    private static final Duration DELAY = Duration.ofSeconds(5);

    private static Instant at(long seconds) {
        return T0.plusSeconds(seconds);
    }

    private static FolderSchedule schedule() {
        return new FolderSchedule(DELAY, Duration.ofMinutes(1), Duration.ofHours(1), T0);
    }

    /** A schedule that finished its first sync at T0. */
    private static FolderSchedule settled() {
        FolderSchedule s = schedule();
        s.syncStarted();
        s.syncFinished(T0, false);
        return s;
    }

    @Test
    void theFirstSyncIsDueAtOnce() {
        assertEquals(FolderSchedule.Due.SYNC, schedule().due(T0));
    }

    @Test
    void aChangeIsNotSentBeforeTheSendDelayHasPassed() {
        FolderSchedule s = settled();
        s.changed(at(10));

        assertEquals(FolderSchedule.Due.NONE, s.due(at(14)));
    }

    @Test
    void aChangeIsSentOnceTheSendDelayHasPassedWithoutFurtherChanges() {
        FolderSchedule s = settled();
        s.changed(at(10));

        assertEquals(FolderSchedule.Due.SYNC, s.due(at(15)));
    }

    @Test
    void aFurtherChangeRestartsTheQuietTime() {
        FolderSchedule s = settled();
        s.changed(at(10));
        s.changed(at(13));

        assertEquals(FolderSchedule.Due.NONE, s.due(at(15)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(18)));
    }

    @Test
    void theVersionIsCheckedEveryCheckInterval() {
        FolderSchedule s = settled();

        assertEquals(FolderSchedule.Due.NONE, s.due(at(59)));
        assertEquals(FolderSchedule.Due.CHECK, s.due(at(60)));
    }

    @Test
    void aCheckThatFindsTheSameVersionSchedulesTheNextCheckOnly() {
        FolderSchedule s = settled();
        s.checked(at(60), false);

        assertEquals(FolderSchedule.Due.NONE, s.due(at(61)));
        assertEquals(FolderSchedule.Due.CHECK, s.due(at(120)));
    }

    @Test
    void aCheckThatFindsAnotherVersionMakesASyncDueAtOnce() {
        FolderSchedule s = settled();
        s.checked(at(60), true);

        assertEquals(FolderSchedule.Due.SYNC, s.due(at(60)));
    }

    @Test
    void theWholeFolderIsSyncedEveryRescanInterval() {
        FolderSchedule s = settled();
        s.checked(at(3599), false);

        assertEquals(FolderSchedule.Due.SYNC, s.due(at(3600)));
    }

    @Test
    void aSyncDelaysTheNextCheckAndRescan() {
        FolderSchedule s = schedule();
        s.syncStarted();
        s.syncFinished(at(30), false);

        assertEquals(FolderSchedule.Due.NONE, s.due(at(89)));
        assertEquals(FolderSchedule.Due.CHECK, s.due(at(90)));
    }

    @Test
    void anUnfinishedSyncIsRetriedAfterTheSendDelayThenAfterTwiceAsLongEachTime() {
        FolderSchedule s = schedule();
        s.syncStarted();
        s.syncFinished(T0, true);
        assertEquals(FolderSchedule.Due.NONE, s.due(at(4)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(5)));

        s.syncStarted();
        s.syncFinished(at(5), true);
        assertEquals(FolderSchedule.Due.NONE, s.due(at(14)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(15)));

        s.syncStarted();
        s.syncFinished(at(15), true);
        assertEquals(FolderSchedule.Due.NONE, s.due(at(34)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(35)));
    }

    @Test
    void retryWaitsNeverGrowBeyondTheRescanInterval() {
        FolderSchedule s = new FolderSchedule(Duration.ofSeconds(5), Duration.ofHours(2), Duration.ofMinutes(2), T0);
        Instant now = T0;
        for (int i = 0; i < 6; i++) {
            s.syncStarted();
            s.syncFinished(now, true);
            now = s.nextWake();
        }

        s.syncStarted();
        s.syncFinished(now, true);

        assertEquals(now.plus(Duration.ofMinutes(2)), s.nextWake());
    }

    @Test
    void retryWaitsAfterFailuresNeverGrowBeyondFiveMinutes() {
        FolderSchedule s = schedule();
        Instant now = T0;
        for (int i = 0; i < 12; i++) {
            s.failed(now);
            assertFalse(s.nextWake().isAfter(now.plus(Duration.ofMinutes(5))), "wait " + i);
            now = s.nextWake();
        }

        s.failed(now);

        assertEquals(now.plus(Duration.ofMinutes(5)), s.nextWake());
    }

    @Test
    void aSendDelayLongerThanFiveMinutesStillRetriesAfterFive() {
        FolderSchedule s = new FolderSchedule(Duration.ofMinutes(20), Duration.ofMinutes(1), Duration.ofHours(1), T0);

        s.failed(T0);

        assertEquals(T0.plus(Duration.ofMinutes(5)), s.nextWake());
    }

    @Test
    void aSyncThatFinishesCleanStopsTheRetriesAndStartsOver() {
        FolderSchedule s = schedule();
        s.syncStarted();
        s.syncFinished(T0, true);
        s.syncStarted();
        s.syncFinished(at(5), true);
        s.syncStarted();
        s.syncFinished(at(15), false);
        s.syncStarted();
        s.syncFinished(at(20), true);

        assertEquals(at(25), s.nextWake());
    }

    @Test
    void whileTheServerCannotBeReachedOnlyRetriesRunAndTheyBackOff() {
        FolderSchedule s = settled();
        s.failed(at(1));

        assertEquals(FolderSchedule.Due.NONE, s.due(at(5)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(6)));
        s.syncStarted();
        s.failed(at(6));
        assertEquals(FolderSchedule.Due.NONE, s.due(at(15)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(16)));
    }

    @Test
    void changesAndChecksDoNotWakeAFailingFolderBeforeItsRetry() {
        FolderSchedule s = settled();
        s.failed(at(1));
        s.changed(at(2));

        assertEquals(FolderSchedule.Due.NONE, s.due(at(5)));
        assertEquals(at(6), s.nextWake());
    }

    @Test
    void aSyncAfterFailuresResumesNormalChecksAndStartsTheRetryWaitsOver() {
        FolderSchedule s = settled();
        s.failed(at(1));
        s.syncStarted();
        s.failed(at(6));
        s.syncStarted();
        s.syncFinished(at(16), false);

        assertEquals(FolderSchedule.Due.NONE, s.due(at(30)));
        assertEquals(FolderSchedule.Due.CHECK, s.due(at(76)));
        s.failed(at(80));
        assertEquals(at(85), s.nextWake());
    }

    @Test
    void aChangeDuringASyncIsKeptForTheNextOne() {
        FolderSchedule s = settled();
        s.changed(at(10));
        s.syncStarted();
        s.changed(at(12));
        s.syncFinished(at(13), false);

        assertTrue(s.hasChange());
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(17)));
    }

    @Test
    void aChangeSeenBeforeASyncStartedIsDoneWithOnceItRuns() {
        FolderSchedule s = settled();
        s.changed(at(10));
        s.syncStarted();

        assertFalse(s.hasChange());
        s.syncFinished(at(12), false);
        assertEquals(FolderSchedule.Due.NONE, s.due(at(30)));
    }

    @Test
    void aNewSendDelayAppliesToAPendingChange() {
        FolderSchedule s = settled();
        s.changed(at(10));
        s.sendDelay(Duration.ofSeconds(2));

        assertEquals(FolderSchedule.Due.SYNC, s.due(at(12)));
    }

    @Test
    void theNextWakeIsTheEarliestOfTheDueTimes() {
        FolderSchedule s = settled();
        s.changed(at(10));

        assertEquals(at(15), s.nextWake());
    }

    @Test
    void aSyncAskedForIsDueAtOnce() {
        FolderSchedule s = settled();
        s.syncNow();

        assertEquals(FolderSchedule.Due.SYNC, s.due(at(1)));
        assertEquals(Instant.EPOCH, s.nextWake());
        s.syncStarted();
        assertEquals(FolderSchedule.Due.NONE, s.due(at(1)));
    }
    @Test
    void settingTheSameSendDelayAgainKeepsTheGrowingRetryWaits() {
        FolderSchedule s = schedule();
        s.failed(at(0));
        s.sendDelay(DELAY);
        s.failed(at(5));

        assertEquals(at(15), s.nextWake());
    }

    @Test
    void aWaitedOutChangeIsTheOnlyReasonForASyncWhenNothingElseIsDue() {
        FolderSchedule s = settled();
        s.changed(at(10));

        assertFalse(s.onlyChangeDue(at(14)));
        assertTrue(s.onlyChangeDue(at(15)));
    }

    @Test
    void aChangeIsNotTheOnlyReasonWhenARescanOrARequestedSyncIsDue() {
        FolderSchedule s = settled();
        s.changed(at(10));
        assertFalse(s.onlyChangeDue(T0.plus(Duration.ofHours(1))));

        s.syncNow();
        assertFalse(s.onlyChangeDue(at(15)));
    }
}
