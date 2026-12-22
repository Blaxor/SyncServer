package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TwoWaySyncScenariosTest extends SyncDevicesTestBase {

    private static final long YEAR_2001 = 978_307_200_000L;

    @Test
    void aFileCopiedInWithAnOldTimestampIsStillSentAndReceived() throws Exception {
        write(pc.file("old/photo.txt"), "copied from an old backup", YEAR_2001);

        FolderSync.Outcome sent = pc.sync();
        laptop.sync();

        assertEquals(2, sent.entriesSent());
        assertEquals("copied from an old backup", laptop.read("old/photo.txt"));
    }

    @Test
    void anOldDatedFileCopiedOverASyncedOneIsSentWhenOnlyThisSideChanged() throws Exception {
        write(pc.file("a.txt"), "current", now() - 60_000);
        pc.sync();
        laptop.sync();
        write(laptop.file("a.txt"), "restored from a backup", YEAR_2001);

        FolderSync.Outcome sent = laptop.sync();
        pc.sync();

        assertEquals(1, sent.entriesSent());
        assertEquals("restored from a backup", pc.read("a.txt"));
        assertEquals("restored from a backup", Files.readString(onServer("a.txt")));
    }

    @Test
    void anOldDatedFileCopiedOverASyncedOneLosesToANewerEditMadeElsewhere() throws Exception {
        write(pc.file("a.txt"), "current", now() - 600_000);
        pc.sync();
        laptop.sync();
        write(pc.file("a.txt"), "edited on the pc", now() - 5_000);
        pc.sync();
        write(laptop.file("a.txt"), "restored from a backup", YEAR_2001);

        laptop.sync();

        assertEquals("edited on the pc", laptop.read("a.txt"));
        assertEquals("edited on the pc", Files.readString(onServer("a.txt")));
    }

    @Test
    void aDeleteIsSentToTheServerAndTheServerCopyIsRemoved() throws Exception {
        Files.writeString(pc.file(".nodefilesync-folder-id"), FOLDER_ID);
        write(pc.file("a.txt"), "a", now() - 60_000);
        write(pc.file("sub/b.txt"), "b", now() - 60_000);
        pc.sync();
        laptop.sync();
        Files.delete(pc.file("a.txt"));
        Files.delete(pc.file("sub/b.txt"));
        Files.delete(pc.file("sub"));

        FolderSync.Outcome o = pc.sync();

        assertEquals(3, o.deletionsSent());
        assertEquals(0, o.entriesSent());
        assertFalse(Files.exists(onServer("a.txt")));
        assertFalse(Files.exists(onServer("sub")));
        assertEquals("a", laptop.read("a.txt"));
    }

    @Test
    void aFileAppendedToWhileItIsHashedIsNeverSentHalfRecordedAndTheRestSyncs() throws Exception {
        Files.write(pc.file("growing.log"), new byte[2_000_000]);
        write(pc.file("stable.txt"), "stable", now() - 60_000);
        AtomicBoolean stop = new AtomicBoolean();
        Thread writer = new Thread(() -> {
            try (RandomAccessFile raf = new RandomAccessFile(pc.file("growing.log").toFile(), "rw")) {
                byte[] block = new byte[4096];
                while (!stop.get()) {
                    raf.seek(raf.length());
                    raf.write(block);
                }
            } catch (Exception ignored) {
                // the writer only makes the file change
            }
        });
        writer.start();
        FolderSync.Outcome o;
        try {
            o = pc.sync();
        } finally {
            stop.set(true);
            writer.join();
        }

        assertEquals("stable", Files.readString(onServer("stable.txt")));
        for (TFileMetadata f : pc.sync.manifest(FOLDER_ID).getManifest().getFilesList()) {
            long chunked = f.getChunksList().stream().mapToLong(c -> c.getLength()).sum();
            assertEquals(f.getSize(), chunked, f.getNameWithExtension());
        }
        assertTrue(o.notReady().isEmpty() || o.notReady().equals(List.of("growing.log")), o.notReady().toString());
        assertFalse(o.notReady().contains("stable.txt"));
    }
}
