package ro.deiutzentertainment.nodefilesync.cli.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActivityLogTest {

    @TempDir
    Path tmp;

    private ActivityLog log(long maxBytes, int files) {
        Clock clock = Clock.fixed(Instant.parse("2026-12-12T10:00:00Z"), ZoneOffset.UTC);
        return new ActivityLog(tmp.resolve("agent.log"), maxBytes, files, clock);
    }

    @Test
    void d5_100_aLineHasTheTimeTheLevelAndTheText() throws Exception {
        log(1000, 3).write(ActivityLog.INFO, "saves: sent 2 entries");

        assertEquals(List.of("2026-12-12T10:00:00Z info saves: sent 2 entries"),
                Files.readAllLines(tmp.resolve("agent.log")));
    }

    @Test
    void d5_101_theTailIsTheLastLinesOldestFirst() {
        ActivityLog log = log(10_000, 3);
        for (int i = 1; i <= 5; i++) {
            log.write(ActivityLog.INFO, "line " + i);
        }

        List<String> tail = log.tail(2);

        assertEquals(2, tail.size());
        assertTrue(tail.get(0).endsWith("line 4") && tail.get(1).endsWith("line 5"), tail.toString());
    }

    @Test
    void d5_102_aLogThatNeverWrittenHasNoLines() {
        assertTrue(log(1000, 3).tail(10).isEmpty());
    }

    @Test
    void d5_103_aFullFileIsReplacedAndTheOldOneKeptNumbered() throws Exception {
        ActivityLog log = log(120, 3);
        for (int i = 1; i <= 6; i++) {
            log.write(ActivityLog.INFO, "line number " + i);
        }

        assertTrue(Files.exists(tmp.resolve("agent.log.1")));
        assertTrue(Files.size(tmp.resolve("agent.log")) <= 120);
        assertTrue(Files.readString(tmp.resolve("agent.log")).contains("line number 6"));
    }

    @Test
    void d5_104_onlyTheGivenNumberOfFilesIsKept() throws Exception {
        ActivityLog log = log(60, 3);
        for (int i = 1; i <= 30; i++) {
            log.write(ActivityLog.INFO, "line number " + i);
        }

        assertTrue(Files.exists(tmp.resolve("agent.log.1")));
        assertTrue(Files.exists(tmp.resolve("agent.log.2")));
        assertFalse(Files.exists(tmp.resolve("agent.log.3")));
    }

    @Test
    void d5_105_theTailReadsOnIntoTheRotatedFiles() {
        ActivityLog log = log(100, 4);
        for (int i = 1; i <= 8; i++) {
            log.write(ActivityLog.INFO, "line number " + i);
        }

        List<String> tail = log.tail(6);

        assertEquals(6, tail.size());
        assertTrue(tail.get(5).endsWith("line number 8"), tail.toString());
        assertTrue(tail.get(0).endsWith("line number 3"), tail.toString());
    }

    @Test
    void d5_106_theOldestFileIsDeletedNotTheNewest() {
        ActivityLog log = log(60, 2);
        for (int i = 1; i <= 20; i++) {
            log.write(ActivityLog.INFO, "line number " + i);
        }

        List<String> all = log.tail(100);

        assertTrue(all.get(all.size() - 1).endsWith("line number 20"));
        assertFalse(all.stream().anyMatch(l -> l.endsWith("line number 1")));
    }

    @Test
    void d5_107_recentErrorsAreOnlyTheErrorLines() {
        ActivityLog log = log(10_000, 3);
        log.write(ActivityLog.INFO, "saves: up to date");
        log.write(ActivityLog.ERROR, "saves: cannot reach the server");
        log.write(ActivityLog.INFO, "an info line saying error in its text");

        List<String> errors = log.recent(ActivityLog.ERROR, 5);

        assertEquals(1, errors.size());
        assertTrue(errors.get(0).endsWith("saves: cannot reach the server"));
    }

    @Test
    void d5_108_aTextWithNewlinesStaysOneLine() throws Exception {
        log(1000, 3).write(ActivityLog.INFO, "first\nsecond\r\nthird");

        assertEquals(1, Files.readAllLines(tmp.resolve("agent.log")).size());
    }

    @Test
    void d5_109_aTeeStreamPrintsAndLogsEachLine() throws Exception {
        ActivityLog log = log(10_000, 3);
        ByteArrayOutputStream console = new ByteArrayOutputStream();
        PrintStream tee = log.tee(new PrintStream(console, true), ActivityLog.ERROR);

        tee.println("saves: cannot reach the server");
        tee.print("half a line");
        tee.flush();

        assertEquals("saves: cannot reach the server" + System.lineSeparator() + "half a line", console.toString());
        assertEquals(1, log.recent(ActivityLog.ERROR, 5).size());
    }

    @Test
    void d5_110_aLogInAFolderThatCannotBeWrittenDoesNotThrow() throws Exception {
        Path blocker = Files.writeString(tmp.resolve("file"), "x");
        new ActivityLog(blocker.resolve("agent.log"), 1000, 3, Clock.systemUTC()).write(ActivityLog.INFO, "text");
    }
}
