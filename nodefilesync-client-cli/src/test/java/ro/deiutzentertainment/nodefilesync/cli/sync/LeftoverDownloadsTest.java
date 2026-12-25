package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.apply.InsufficientDiskSpaceException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What stays of a download that did not finish: chunks still wanted are kept, everything else is removed. */
class LeftoverDownloadsTest extends SwarmTestBase {

    private static final String CHUNK = "chunk-";

    @BeforeEach
    void joinTheFolder() throws Exception {
        pc.sync();
        laptop.sync();
    }

    // ---- helpers

    /** The files in the laptop's temporary download folders. */
    private List<Path> temporaryFiles() {
        try (Stream<Path> all = Files.walk(laptop.state)) {
            return all.filter(p -> p.toString().contains("/tmp/files/")).filter(Files::isRegularFile).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The ids of the chunks the laptop keeps for later. */
    private Set<String> keptChunks() {
        Set<String> ids = new HashSet<>();
        for (Path p : temporaryFiles()) {
            String name = p.getFileName().toString();
            if (name.startsWith(CHUNK) && !name.endsWith(".part")) {
                ids.add(name.substring(CHUNK.length()));
            }
        }
        return ids;
    }

    /** Sends the file from the pc and lets the laptop download two of its chunks. */
    private void downloadPartOf(String path, byte[] bytes) throws Exception {
        sendFromPc(path, bytes);
        serverAnswers(laptop, cutOffAfter(2));
        assertThrows(StatusRuntimeException.class, laptop::sync);
        assertEquals(2, keptChunks().size());
        askedServer.clear();
    }

    /** Lets the laptop's disk get full once two chunks are stored. */
    private Function<String, StatusRuntimeException> diskFullAfterTwoChunks() {
        AtomicInteger asked = new AtomicInteger();
        return id -> {
            if (asked.getAndIncrement() < 2) {
                return null;
            }
            long end = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (keptChunks().size() < 2 && System.nanoTime() < end) {
                Thread.onSpinWait();
            }
            throw diskFull();
        };
    }

    private static InsufficientDiskSpaceException diskFull() {
        return new InsufficientDiskSpaceException(new IOException("No space left on device"));
    }

    /** Remembers what the sync reported as removed. */
    private static final class Removals implements FolderSync.Progress {
        final List<String> reported = new ArrayList<>();

        @Override
        public void transferred(long doneBytes, long totalBytes) {
        }

        @Override
        public void removedLeftovers(int files, long bytes) {
            reported.add(files + " files, " + bytes + " bytes");
        }
    }

    // ---- a newer version

    @Test
    void theChunksOfAReplacedVersionAreRemovedEvenWhenTheDiskIsFull() throws Exception {
        downloadPartOf("world.sav", content(1, BIG));
        sendFromPc("world.sav", content(2, BIG));
        laptop.freeBytes.set(10);

        assertTrue(laptop.sync().pausedForSpace());

        assertEquals(Set.of(), keptChunks());
    }

    @Test
    void theChunksThatANewVersionStillUsesAreKept() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        String last = chunksOf("world.sav").getLast();
        serverAnswers(laptop, id -> id.equals(last) ? notOnServer() : null);
        laptop.sync();
        Set<String> kept = keptChunks();
        save[BIG - 1]++;
        sendFromPc("world.sav", save);
        askedServer.clear();
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
        Set<String> expected = new HashSet<>(chunksOf("world.sav"));
        expected.removeAll(kept);
        assertEquals(expected, new HashSet<>(askedServer));
        assertEquals(1, askedServer.size());
    }

    // ---- the disk fills up during a download

    @Test
    void downloadedChunksAreKeptWhenTheDiskFillsUpDuringTheDownload() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        serverAnswers(laptop, diskFullAfterTwoChunks());

        assertTrue(laptop.sync().pausedForSpace());

        Set<String> missing = new HashSet<>(chunksOf("world.sav"));
        missing.removeAll(keptChunks());
        assertEquals(2, keptChunks().size());
        askedServer.clear();
        serverAnswers(laptop, id -> null);
        laptop.sync();
        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
        assertEquals(missing, new HashSet<>(askedServer));
    }

    @Test
    void downloadedChunksAreKeptWhenTheDiskFillsUpWhileTheFileIsPutTogether() throws Exception {
        sendFromPc("world.sav", content(1, BIG));
        String missing = chunksOf("world.sav").getLast();
        AtomicInteger asked = new AtomicInteger();
        serverAnswers(laptop, id -> {
            if (!id.equals(missing)) {
                return null;
            }
            if (asked.getAndIncrement() == 0) {
                return notOnServer();
            }
            throw diskFull();
        });

        assertTrue(laptop.sync().pausedForSpace());

        Set<String> expected = new HashSet<>(chunksOf("world.sav"));
        expected.remove(missing);
        assertEquals(expected, keptChunks());
    }

    // ---- a download that waits for an open file

    @Test
    void aWaitingDownloadIsNotRepeatedWhenAnotherFileChanges() throws Exception {
        Files.createDirectories(pc.file("sub"));
        sendFromPc("sub/world.sav", content(1, BIG));
        laptop.sync();
        byte[] save = content(2, BIG);
        sendFromPc("sub/world.sav", save);
        // A file in a folder without write permission cannot be replaced, like one that is open on Windows.
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("r-xr-xr-x"));
        FolderSync.Outcome blocked = laptop.sync();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        assertEquals(List.of("sub/world.sav"), blocked.waiting());
        sendFromPc("other.sav", content(3, 1000));
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("sub/world.sav")));
        assertEquals(chunksOf("other.sav"), List.copyOf(askedServer));
    }

    @Test
    void aWaitingDownloadKeepsOnlyItsChunks() throws Exception {
        Files.createDirectories(pc.file("sub"));
        sendFromPc("sub/world.sav", content(1, BIG));
        laptop.sync();
        sendFromPc("sub/world.sav", content(2, BIG));
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("r-xr-xr-x"));

        laptop.sync();
        laptop.sync();

        List<String> names = temporaryFiles().stream().map(p -> p.getFileName().toString()).toList();
        Files.setPosixFilePermissions(laptop.file("sub"), PosixFilePermissions.fromString("rwxr-xr-x"));
        assertEquals(new HashSet<>(chunksOf("sub/world.sav")), keptChunks());
        assertEquals(chunksOf("sub/world.sav").size(), names.size(), names.toString());
    }

    // ---- other leftovers

    @Test
    void filesLeftByACrashAreRemovedAndTheChunksAreUsed() throws Exception {
        downloadPartOf("world.sav", content(1, BIG));
        Path dir = temporaryFiles().getFirst().getParent();
        Files.write(dir.resolve("assemble-1.tmp"), new byte[100]);
        Files.write(dir.resolve("chunk-ab-1.part"), new byte[100]);
        Set<String> kept = keptChunks();
        laptop.freeBytes.set(10);

        laptop.sync();

        assertEquals(kept, keptChunks());
        assertEquals(2, temporaryFiles().size());
    }

    @Test
    void anUnfinishedDownloadIsKeptHoweverOldItIs() throws Exception {
        byte[] save = content(1, BIG);
        downloadPartOf("world.sav", save);
        for (Path p : temporaryFiles()) {
            Files.setLastModifiedTime(p, FileTime.fromMillis(now() - Duration.ofDays(1000).toMillis()));
        }
        serverAnswers(laptop, id -> null);

        laptop.sync();

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
        assertEquals(chunksOf("world.sav").size() - 2, askedServer.size());
    }

    @Test
    void nothingIsLeftWhenTheFileHereChangedDuringTheDownload() throws Exception {
        sendFromPc("world.sav", content(1, BIG));
        serverAnswers(laptop, id -> {
            try {
                Files.writeString(laptop.file("world.sav"), "written here");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return null;
        });

        laptop.sync();

        assertEquals("written here", laptop.read("world.sav"));
        assertEquals(List.of(), temporaryFiles());
    }

    // ---- telling about it

    @Test
    void removedLeftoversAreReportedOnceWithTheirSize() throws Exception {
        downloadPartOf("world.sav", content(1, BIG));
        long bytes = 0;
        for (Path p : temporaryFiles()) {
            bytes += Files.size(p);
        }
        sendFromPc("world.sav", content(2, BIG));
        serverAnswers(laptop, id -> null);
        Removals removals = new Removals();

        laptop.sync.sync(laptop.folder, removals);

        assertEquals(List.of("2 files, " + bytes + " bytes"), removals.reported);
    }

    @Test
    void aFinishedDownloadReportsNoLeftovers() throws Exception {
        downloadPartOf("world.sav", content(1, BIG));
        serverAnswers(laptop, id -> null);
        Removals removals = new Removals();

        assertFalse(laptop.sync.sync(laptop.folder, removals).pausedForSpace());

        assertEquals(List.of(), removals.reported);
        assertEquals(List.of(), temporaryFiles());
    }
}
