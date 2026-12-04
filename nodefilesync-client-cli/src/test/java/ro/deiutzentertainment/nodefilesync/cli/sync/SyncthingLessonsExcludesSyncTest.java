package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ManagedChannel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsExcludesSyncTest {

    private static final String FOLDER_ID = "1f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path local;
    private TestSyncServer server;
    private ManagedChannel channel;
    private FolderSync sync;

    @BeforeEach
    void setUp() throws Exception {
        local = Files.createDirectories(tmp.resolve("pc/Saves"));
        server = new TestSyncServer(tmp.resolve("server"));
        channel = server.channel();
        sync = new FolderSync(channel, server.enroll("pc"), tmp.resolve("client-state"));
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.close();
    }

    private FolderRecord folder(String... excludes) {
        return new FolderRecord(FOLDER_ID, "Saves", local, List.of(excludes), true, FolderRecord.DEFAULT_SEND_DELAY);
    }

    private Path onServer(String relative) {
        return server.files.resolve("Saves").resolve(relative);
    }

    private FolderSync.Outcome run(FolderRecord f) throws Exception {
        return sync.sync(f, (d, t) -> { });
    }

    private void write(String relative, String content) throws Exception {
        Path p = local.resolve(relative);
        Files.createDirectories(p.getParent());
        Files.writeString(p, content);
    }

    @Test
    void ruleAddedAfterFirstSyncStopsFurtherSendsOfThatFile() throws Exception {
        write("a.log", "v1");
        run(folder());
        assertTrue(Files.exists(onServer("a.log")));

        write("a.log", "v2 changed");
        run(folder("*.log"));

        assertEquals("v1", Files.readString(onServer("a.log")));
    }

    @Test
    void excludedFileProducesNoChangeOnRepeatedScans() throws Exception {
        write("a.log", "x");
        write("b.txt", "y");
        FolderRecord f = folder("*.log");
        run(f);
        FolderSync.Outcome second = run(f);
        FolderSync.Outcome third = run(f);

        assertEquals(0, second.entriesSent());
        assertEquals(0, third.entriesSent());
        assertFalse(Files.exists(onServer("a.log")));
    }

    @Test
    void removedRuleSendsTheFileOnTheNextScan() throws Exception {
        write("a.log", "x");
        run(folder("*.log"));
        assertFalse(Files.exists(onServer("a.log")));

        run(folder());

        assertEquals("x", Files.readString(onServer("a.log")));
    }

    @Test
    void excludeThenReincludeEndsWithEveryFileOnTheServerAndNothingPending() throws Exception {
        write("a.log", "x");
        write("keep/b.txt", "y");
        run(folder("*.log"));
        run(folder());
        FolderSync.Outcome again = run(folder());

        assertEquals(0, again.entriesSent());
        assertEquals("x", Files.readString(onServer("a.log")));
        assertEquals("y", Files.readString(onServer("keep/b.txt")));
    }

    @Test
    void reincludedChildOfWildcardExcludedTreeIsSentWhenItsParentsAreReincluded() throws Exception {
        write("a/b/c/new.txt", "n");
        write("a/other.txt", "o");
        write("z/skip.txt", "s");
        run(folder("*", "!/a/", "!/a/b/", "!/a/b/**"));

        assertEquals("n", Files.readString(onServer("a/b/c/new.txt")));
        assertFalse(Files.exists(onServer("a/other.txt")));
        assertFalse(Files.exists(onServer("z/skip.txt")));
    }

    @Test
    void reincludeUnderExcludedParentSendsNothingFromThatParent() throws Exception {
        write("foo/keep.txt", "k");
        write("foo/other.txt", "o");
        run(folder("foo/", "!foo/keep.txt"));

        assertFalse(Files.exists(onServer("foo/keep.txt")));
        assertFalse(Files.exists(onServer("foo/other.txt")));
    }

    @Test
    void excludedFolderAndItsContentsAreNeverSent() throws Exception {
        write(".git/objects/ab/cd", "obj");
        write("src/main.txt", "m");
        run(folder(".git/"));

        assertFalse(Files.exists(onServer(".git")));
        assertTrue(Files.exists(onServer("src/main.txt")));
    }

    @Test
    void movingAFileIntoAnExcludedFolderAndBackKeepsTheScanWorking() throws Exception {
        write("a.txt", "a");
        write("b.txt", "b");
        FolderRecord f = folder("hidden/");
        run(f);
        Files.createDirectories(local.resolve("hidden"));
        Files.move(local.resolve("a.txt"), local.resolve("hidden/a.txt"));
        run(f);
        Files.move(local.resolve("hidden/a.txt"), local.resolve("a.txt"));
        run(f);

        assertEquals("a", Files.readString(onServer("a.txt")));
        assertEquals("b", Files.readString(onServer("b.txt")));
        assertFalse(Files.exists(onServer("hidden")));
    }

    @Test
    void sentCountMatchesOnlyNonExcludedEntries() throws Exception {
        for (int i = 0; i < 10; i++) {
            write("f" + i + (i % 2 == 0 ? ".tmp" : ".dat"), "c" + i);
        }
        FolderSync.Outcome o = run(folder("*.tmp"));

        assertEquals(5, o.entriesSent());
        for (int i = 0; i < 10; i++) {
            assertEquals(i % 2 != 0, Files.exists(onServer("f" + i + ".dat")) || Files.exists(onServer("f" + i + ".tmp")), "f" + i);
        }
    }

    @Test
    void excludedFileNeverAppearsOnServerEvenWhenEditedAcrossScans() throws Exception {
        FolderRecord f = folder("desktop.ini");
        for (int i = 0; i < 3; i++) {
            write("sub/desktop.ini", "v" + i);
            write("sub/real.txt", "r" + i);
            run(f);
        }
        assertFalse(Files.exists(onServer("sub/desktop.ini")));
        assertEquals("r2", Files.readString(onServer("sub/real.txt")));
    }

    @Disabled("Bug: excluded folders are still walked, so an unreadable excluded folder is reported as a local problem")
    @Test
    void unreadableExcludedFolderCausesNoReportedProblem() throws Exception {
        write("secret/inner/data.bin", "d");
        write("ok.txt", "ok");
        Path inner = local.resolve("secret/inner");
        Files.setPosixFilePermissions(inner, PosixFilePermissions.fromString("---------"));
        try {
            FolderSync.Outcome o = run(folder("secret/"));
            assertTrue(o.refusedHere().isEmpty(), o.refusedHere().toString());
        } finally {
            Files.setPosixFilePermissions(inner, PosixFilePermissions.fromString("rwx------"));
        }
    }
}
