package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.ClientInterceptors;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.InMemoryFolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deletion lessons: removing a folder from a device and ending a share leave clean state and never lose files. */
class SyncthingLessonsDeletionsRemoveTest extends SyncDevicesTestBase {

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();

    private void marker(Device d) throws Exception {
        Files.writeString(d.file(FolderMarkerFile.FILE_NAME), FOLDER_ID);
    }

    private void synced() throws Exception {
        write(pc.file("a.txt"), "alpha", now() - 60_000);
        write(pc.file("sub/b.txt"), "beta", now() - 60_000);
        marker(pc);
        marker(laptop);
        pc.sync();
        laptop.sync();
    }

    private int remove(Device d, boolean keepFiles) throws Exception {
        InMemoryFolderRegistry registry = new InMemoryFolderRegistry();
        registry.update(d.folder);
        PrintStream stream = new PrintStream(out, true);
        return new FolderRemove(d.sync, registry, d.state, stream, stream)
                .run(d.folder, new FolderRemove.Options(keepFiles, false, true), q -> {
                    throw new AssertionError("no question expected");
                });
    }

    private long memberships(Device d) {
        return server.state().devices(FOLDER_ID).getDevicesList().stream()
                .filter(m -> m.getDeviceId().equals(d.credentials.getDeviceId())).count();
    }

    @Test
    void removingAFolderAndJoiningItAgainAtTheSamePathStartsCleanWithoutDoubledState() throws Exception {
        synced();
        long version = serverVersion();
        int entries = server.state().manifest(FOLDER_ID).getFilesCount();

        assertEquals(0, remove(laptop, false), out.toString());
        Files.createDirectories(laptop.dir);
        FolderSync.Outcome o = laptop.sync();

        assertEquals(3, o.entriesReceived());
        assertEquals(version, serverVersion());
        assertEquals(entries, server.state().manifest(FOLDER_ID).getFilesCount());
        assertEquals(1, memberships(laptop));
        assertEquals("alpha", laptop.read("a.txt"));
    }

    @Test
    void filesKeptByARemovalAreNeverOverwrittenWhenTheFolderIsJoinedIntoTheSamePathAgain() throws Exception {
        synced();
        assertEquals(0, remove(laptop, true), out.toString());
        write(laptop.file("a.txt"), "my own text", now() - 1000);
        FolderJoin join = new FolderJoin(laptop.sync, new InMemoryFolderRegistry());

        FolderSync.SyncException refused = assertThrows(FolderSync.SyncException.class,
                () -> join.join(FOLDER_ID, "Docs", laptop.dir, List.of(), QUIET));

        assertTrue(refused.getMessage().contains("not empty"), refused.getMessage());
        assertEquals("my own text", laptop.read("a.txt"));
        assertEquals("alpha", Files.readString(onServer("a.txt")));
    }

    @Test
    void anEndedShareDuringAPushEndsCleanlyKeepsTheFilesAndTheServerKeepsAnswering() throws Exception {
        synced();
        write(pc.file("new.txt"), "unsent", now() - 1000);
        pc.sync = new FolderSync(ClientInterceptors.intercept(pc.channel,
                beforeCall(SyncServiceGrpc.getPushMethod(), new AtomicBoolean(), () -> server.unshare(FOLDER_ID))),
                pc.credentials, pc.state, Clock.systemUTC(), p -> Long.MAX_VALUE);

        assertThrows(FolderSync.ShareEndedException.class, () -> pc.sync());
        assertThrows(FolderSync.ShareEndedException.class, () -> laptop.sync());

        assertEquals("unsent", pc.read("new.txt"));
        assertEquals("alpha", laptop.read("a.txt"));
        assertFalse(server.unshare(FOLDER_ID));
        assertFalse(server.enroll("another").getDeviceId().isEmpty());
    }

    @Test
    void aFolderWithManyFilesIsRemovedInOneRun() throws Exception {
        for (int i = 0; i < 1500; i++) {
            write(pc.file("many/f" + i + ".txt"), "x" + i, now() - 60_000);
        }
        marker(pc);
        pc.sync();

        assertEquals(0, remove(pc, false), out.toString());

        assertFalse(Files.exists(pc.dir));
        assertEquals(1500, server.state().manifest(FOLDER_ID).getFilesList().stream()
                .filter(f -> f.getEntryType() == ro.deiutzentertainment.nodefilesync.proto.EEntryType.E_ENTRY_TYPE_FILE)
                .count());
    }
}
