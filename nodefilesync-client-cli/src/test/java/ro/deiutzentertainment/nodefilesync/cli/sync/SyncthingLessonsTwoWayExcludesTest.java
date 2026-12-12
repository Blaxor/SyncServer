package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SyncthingLessonsTwoWayExcludesTest extends SyncDevicesTestBase {

    @Test
    void aFileOneDeviceExcludesStillReachesTheOtherDevices() throws Exception {
        Device tablet = third();
        write(pc.file("keep.txt"), "keep", now() - 60_000);
        write(pc.file("skip.log"), "log", now() - 60_000);
        pc.sync();

        laptop.sync.sync(laptop.record("*.log"), QUIET);
        FolderSync.Outcome fromTablet = tablet.sync();

        assertFalse(Files.exists(laptop.file("skip.log")));
        assertEquals("keep", laptop.read("keep.txt"));
        assertEquals("log", tablet.read("skip.log"));
        assertEquals(2, fromTablet.entriesReceived());
    }

    @Test
    void aDeviceWithExcludedItemsIsNotLeftWaitingOnThem() throws Exception {
        write(pc.file("keep.txt"), "keep", now() - 60_000);
        write(pc.file(".DS_Store"), "junk", now() - 60_000);
        pc.sync();

        laptop.sync.sync(laptop.record(".DS_Store"), QUIET);
        FolderSync.Outcome again = laptop.sync.sync(laptop.record(".DS_Store"), QUIET);

        assertEquals(0, again.entriesReceived());
        assertEquals(0, again.entriesSent());
        assertEquals(List.of(), again.notReady());
        assertEquals(List.of(), again.waiting());
    }

    @Test
    void switchingExcludesToMatchEverythingMidwayLeavesTheServerStateOfOtherFilesAlone() throws Exception {
        write(pc.file("a.txt"), "a", now() - 60_000);
        write(pc.file("b.txt"), "b", now() - 60_000);
        pc.sync();
        laptop.sync();
        write(laptop.file("a.txt"), "a edited on the laptop", now() - 1000);

        laptop.sync.sync(laptop.record("*"), QUIET);

        assertEquals("a", Files.readString(onServer("a.txt")));
        assertEquals("b", Files.readString(onServer("b.txt")));
    }

    @Test
    void aLocalFileMatchingAnExcludeIsNeverOverwrittenByANewerServerVersion() throws Exception {
        write(laptop.file("a.log"), "my local log", now() - 600_000);
        write(pc.file("a.log"), "newer log from the pc", now() - 1000);
        pc.sync();

        FolderSync.Outcome o = laptop.sync.sync(laptop.record("*.log"), QUIET);

        assertEquals("my local log", laptop.read("a.log"));
        assertEquals(0, o.entriesReceived());
        assertEquals("newer log from the pc", Files.readString(onServer("a.log")));
    }

    @Test
    void unexcludingEverythingBringsTheDeviceToTheServerState() throws Exception {
        write(pc.file("a.txt"), "a", now() - 60_000);
        write(pc.file("sub/b.txt"), "b", now() - 60_000);
        pc.sync();
        laptop.sync.sync(laptop.record("*"), QUIET);
        assertEquals(List.of(), laptop.names());

        laptop.sync();

        assertEquals(List.of("a.txt", "sub", "sub/b.txt"), laptop.names());
        assertEquals("b", laptop.read("sub/b.txt"));
        assertEquals(0, laptop.sync().entriesReceived());
    }
}
