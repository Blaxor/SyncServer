package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Local deletions wait until no further deletion appears for the hold time; edits and new files do not wait. */
class DeletionHoldTest extends SyncDevicesTestBase {

    private final List<Duration> pauses = new ArrayList<>();
    private final List<Action> duringPause = new ArrayList<>();

    private void holdOn(Device d) {
        d.sync = new FolderSync(d.channel, d.credentials, d.state, Clock.systemUTC(), p -> Long.MAX_VALUE,
                FolderSync.DELETION_HOLD, time -> {
            pauses.add(time);
            if (!duringPause.isEmpty()) {
                try {
                    duringPause.remove(0).run();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        });
    }

    private void marker(Device d) throws Exception {
        Files.writeString(d.file(".nodefilesync-folder-id"), FOLDER_ID);
    }

    private void synced(String path, String text) throws Exception {
        write(pc.file(path), text, now() - 60_000);
        pc.sync();
        laptop.sync();
    }

    @Test
    void aDeletionIsHeldForTheHoldTimeThenSent() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        holdOn(pc);
        Files.delete(pc.file("a.txt"));
        boolean[] stillThere = new boolean[1];
        duringPause.add(() -> stillThere[0] = Files.exists(onServer("a.txt")));

        FolderSync.Outcome o = pc.sync();

        assertEquals(List.of(Duration.ofSeconds(60)), pauses);
        assertTrue(stillThere[0]);
        assertEquals(1, o.deletionsSent());
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Test
    void editsAndNewFilesAreSentWhileDeletionsAreHeld() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        holdOn(pc);
        Files.delete(pc.file("a.txt"));
        write(pc.file("new.txt"), "fresh", now() - 1000);
        boolean[] sent = new boolean[1];
        duringPause.add(() -> sent[0] = Files.exists(onServer("new.txt")) && Files.exists(onServer("a.txt")));

        pc.sync();

        assertTrue(sent[0]);
        assertFalse(Files.exists(onServer("a.txt")));
    }

    @Test
    void aFurtherDeletionDuringTheHoldRestartsIt() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        synced("b.txt", "v1");
        holdOn(pc);
        Files.delete(pc.file("a.txt"));
        duringPause.add(() -> Files.delete(pc.file("b.txt")));

        FolderSync.Outcome o = pc.sync();

        assertEquals(2, pauses.size());
        assertEquals(2, o.deletionsSent());
        assertFalse(Files.exists(onServer("b.txt")));
    }

    @Test
    void aFileThatComesBackDuringTheHoldIsNotDeleted() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        holdOn(pc);
        java.nio.file.Path saved = pc.dir.resolveSibling("a.keep");
        Files.move(pc.file("a.txt"), saved);
        duringPause.add(() -> Files.move(saved, pc.file("a.txt")));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertEquals("v1", Files.readString(onServer("a.txt")));
    }

    @Test
    void aFolderRootThatVanishesDuringTheHoldDeletesNothing() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        holdOn(pc);
        Files.delete(pc.file("a.txt"));
        duringPause.add(() -> deleteTree(pc.dir));

        assertThrows(FolderSync.SyncException.class, () -> pc.sync());
        assertEquals("v1", Files.readString(onServer("a.txt")));
    }

    @Test
    void aMarkerThatVanishesDuringTheHoldDiscardsTheHeldDeletions() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        holdOn(pc);
        Files.delete(pc.file("a.txt"));
        duringPause.add(() -> Files.delete(pc.file(".nodefilesync-folder-id")));

        FolderSync.Outcome o = pc.sync();

        assertEquals(0, o.deletionsSent());
        assertFalse(o.deletionsStopped().isEmpty());
        assertEquals("v1", Files.readString(onServer("a.txt")));
    }

    @Test
    void theHoldIsShownToThePersonRunningTheSync() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        holdOn(pc);
        Files.delete(pc.file("a.txt"));
        List<String> shown = new ArrayList<>();

        pc.sync.sync(pc.folder, new FolderSync.Progress() {
            @Override
            public void transferred(long done, long total) {
            }

            @Override
            public void holding(int deletions, Duration hold) {
                shown.add(deletions + " for " + hold.toSeconds());
            }
        });

        assertEquals(List.of("1 for 60"), shown);
    }

    @Test
    void aSyncWithNothingDeletedDoesNotWait() throws Exception {
        marker(pc);
        synced("a.txt", "v1");
        holdOn(pc);
        write(pc.file("b.txt"), "new", now() - 1000);

        pc.sync();

        assertTrue(pauses.isEmpty());
    }
}
