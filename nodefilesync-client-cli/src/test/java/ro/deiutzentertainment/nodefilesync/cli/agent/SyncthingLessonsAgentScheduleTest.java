package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderSchedule;
import ro.deiutzentertainment.nodefilesync.core.watch.NotReadyFiles;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Agent lessons: when the agent wakes, how it retries, what it remembers, and which intervals it accepts. */
class SyncthingLessonsAgentScheduleTest {

    private static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    private static final Duration DELAY = Duration.ofSeconds(5);

    @TempDir
    Path root;

    private static Instant at(long seconds) {
        return T0.plusSeconds(seconds);
    }

    private static FolderSchedule settled() {
        FolderSchedule s = new FolderSchedule(DELAY, Duration.ofMinutes(1), Duration.ofHours(1), T0);
        s.syncStarted();
        s.syncFinished(T0, false);
        return s;
    }

    @Test
    void anIdleFolderSleepsUntilTheNextCheckInsteadOfPolling() {
        FolderSchedule s = settled();

        assertEquals(FolderSchedule.Due.NONE, s.due(at(1)));
        assertEquals(at(60), s.nextWake());
        assertEquals(FolderSchedule.Due.NONE, s.due(at(59)));
        assertEquals(FolderSchedule.Due.CHECK, s.due(at(60)));
    }

    @Test
    void anIdleFolderWithNoChangeRescansOnlyOnceAnHour() {
        FolderSchedule s = settled();
        Instant t = T0;
        int syncs = 0;
        for (int minute = 1; minute <= 120; minute++) {
            t = at(minute * 60L);
            FolderSchedule.Due due = s.due(t);
            if (due == FolderSchedule.Due.CHECK) {
                s.checked(t, false);
            } else if (due == FolderSchedule.Due.SYNC) {
                syncs++;
                s.syncStarted();
                s.syncFinished(t, false);
            }
        }

        assertEquals(2, syncs, "two hours of quiet are two scans");
    }

    @Test
    void aBurstOfChangesIsOneSyncAfterTheQuietTime() {
        FolderSchedule s = settled();
        for (int i = 0; i < 100; i++) {
            s.changed(at(10).plusMillis(i * 50L));
        }
        Instant lastWrite = at(10).plusMillis(99 * 50L);

        assertEquals(FolderSchedule.Due.NONE, s.due(lastWrite.plusSeconds(4)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(lastWrite.plus(DELAY)));
        s.syncStarted();
        s.syncFinished(lastWrite.plus(DELAY), false);
        assertFalse(s.hasChange());
        assertEquals(FolderSchedule.Due.NONE, s.due(lastWrite.plus(DELAY).plusSeconds(1)));
    }

    @Test
    void aSingleChangeIsSentAfterTheSendDelayNotAtTheNextCheck() {
        FolderSchedule s = settled();
        s.changed(at(20));

        assertEquals(at(25), s.nextWake());
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(25)));
    }

    @Test
    void failedTriesWaitLongerEachTimeAndTheWaitIsNeverZero() {
        FolderSchedule s = settled();
        Instant t = at(100);
        Duration previous = Duration.ZERO;
        for (int i = 0; i < 6; i++) {
            s.failed(t);
            Duration wait = Duration.between(t, s.nextWake());
            assertTrue(wait.compareTo(previous) >= 0, "the wait shrank");
            assertTrue(wait.toMillis() > 0);
            previous = wait;
            t = s.nextWake();
        }
        assertEquals(DELAY.multipliedBy(32), previous);
    }

    @Test
    void failedTriesNeverRunBeforeTheirWaitHasPassed() {
        FolderSchedule s = settled();
        s.failed(at(100));

        assertEquals(FolderSchedule.Due.NONE, s.due(at(101)));
        assertEquals(FolderSchedule.Due.NONE, s.due(at(104)));
        assertEquals(FolderSchedule.Due.SYNC, s.due(at(105)));
    }

    @Test
    void aSuccessfulSyncAfterFailuresStartsTheWaitsOverAndTheVersionCheckResumes() {
        FolderSchedule s = settled();
        s.failed(at(100));
        s.failed(at(105));
        s.failed(at(115));
        s.syncStarted();
        s.syncFinished(at(135), false);
        s.failed(at(200));

        assertEquals(at(205), s.nextWake());
    }

    @Test
    void aVersionDifferenceFoundByTheCheckStartsASyncAtOnce() {
        FolderSchedule s = settled();
        s.checked(at(60), true);

        assertEquals(FolderSchedule.Due.SYNC, s.due(at(60)));
    }

    @Test
    void aVersionCheckThatFindsNothingAddsNoSync() {
        FolderSchedule s = settled();
        s.checked(at(60), false);

        assertEquals(FolderSchedule.Due.NONE, s.due(at(61)));
        assertEquals(at(120), s.nextWake());
    }

    @Test
    void filesStillNotReadyAreTriedAgainAfterGrowingWaitsThatStayBelowTheRescan() {
        FolderSchedule s = settled();
        Instant t = at(10);
        for (int i = 0; i < 20; i++) {
            s.syncStarted();
            s.syncFinished(t, true);
            Duration wait = Duration.between(t, s.nextWake());
            assertTrue(wait.compareTo(Duration.ofHours(1)) <= 0, "wait " + wait);
            t = s.nextWake();
        }
    }

    @Test
    @Disabled("Bug: a folder that failed many times waits up to the hourly rescan before it tries again, "
            + "so it can stay behind for an hour after the server is back (the design says retries double up to the rescan)")
    void aLongOutageDoesNotLeaveTheNextTryAnHourAway() {
        FolderSchedule s = settled();
        Instant t = at(100);
        for (int i = 0; i < 15; i++) {
            s.failed(t);
            t = s.nextWake();
        }

        s.failed(t);

        assertTrue(Duration.between(t, s.nextWake()).compareTo(Duration.ofMinutes(5)) <= 0,
                "next try in " + Duration.between(t, s.nextWake()));
    }

    @Test
    void theFileListFollowsTheLatestSyncSoFixedAndDeletedFilesLeaveIt() {
        NotReadyFiles files = new NotReadyFiles();
        files.update(Set.of("a.sav", "b.sav", "c.sav"), at(0));

        files.update(Set.of("b.sav"), at(30));

        assertEquals(java.util.List.of("b.sav"), files.all());
        files.update(Set.of(), at(60));
        assertTrue(files.all().isEmpty());
    }

    @Test
    void aFileKeepsTheTimeItWasFirstNotReadyAndIsListedAsChangingAfterFiveMinutes() {
        NotReadyFiles files = new NotReadyFiles();
        files.update(Set.of("a.sav"), at(0));
        files.update(Set.of("a.sav"), at(240));

        assertTrue(files.changing(at(299), Duration.ofMinutes(5)).isEmpty());
        assertEquals(java.util.List.of("a.sav"), files.changing(at(300), Duration.ofMinutes(5)));
    }

    @Test
    void anIntervalIsUsedExactlyAsEntered() {
        AgentSettings s = AgentSettings.fromEnvironment(name ->
                name.equals(AgentSettings.RESCAN_VARIABLE) ? "5400" : name.equals(AgentSettings.VERSION_CHECK_VARIABLE) ? " 90 " : null);

        assertEquals(Duration.ofSeconds(5400), s.rescan());
        assertEquals(Duration.ofSeconds(90), s.versionCheck());
    }

    @Test
    void anAbsurdIntervalIsRefusedAtStartWithItsNameAndValue() {
        for (String bad : new String[] {"0", "-5", "99999999999999999999", "604801", "ten", "1.5"}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> AgentSettings.fromEnvironment(name ->
                            name.equals(AgentSettings.RESCAN_VARIABLE) ? bad : null), bad);
            assertTrue(e.getMessage().contains(AgentSettings.RESCAN_VARIABLE), e.getMessage());
        }
    }

    @Test
    void theDefaultsAreFiveMinutesOneMinuteAndOneHour() {
        AgentSettings s = AgentSettings.fromEnvironment(name -> null);

        assertEquals(Duration.ofMinutes(1), s.versionCheck());
        assertEquals(Duration.ofHours(1), s.rescan());
        assertEquals(Duration.ofMinutes(5), s.changingAfter());
    }

    @Test
    @Disabled("Bug: the list of the sync's own writes keeps an entry for every path forever, "
            + "even after the person changed the file, so a long-running agent grows without bound")
    void theOwnWritesListForgetsPathsThatNoLongerLookAsTheSyncLeftThem() throws Exception {
        OwnWrites own = new OwnWrites(root);
        for (int i = 0; i < 2000; i++) {
            Path file = root.resolve("f" + i);
            Files.writeString(file, "x");
            own.wrote("f" + i);
            Files.writeString(file, "changed by the person");
            Files.setLastModifiedTime(file, FileTime.fromMillis(1_000));
            assertFalse(own.isOwn("f" + i));
        }

        Field field = OwnWrites.class.getDeclaredField("written");
        field.setAccessible(true);

        assertEquals(0, ((Map<?, ?>) field.get(own)).size());
    }

    @Test
    void aPathTheSyncWroteIsNotTakenForAChangeButAPersonsEditIs() throws Exception {
        OwnWrites own = new OwnWrites(root);
        Files.writeString(root.resolve("a.sav"), "from sync");
        own.wrote("a.sav");
        assertTrue(own.isOwn("a.sav"));

        Files.writeString(root.resolve("a.sav"), "person wrote more");

        assertFalse(own.isOwn("a.sav"));
    }
}
