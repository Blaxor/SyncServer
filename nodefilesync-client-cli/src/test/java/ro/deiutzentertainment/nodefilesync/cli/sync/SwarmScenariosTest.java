package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.cli.peer.PeerServer;
import ro.deiutzentertainment.nodefilesync.core.peer.HeldChunks;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Whole syncs between several devices when a device holds only a part, is damaged, stops or loses power. */
class SwarmScenariosTest extends SwarmTestBase {

    @BeforeEach
    void joinTheFolder() throws Exception {
        pc.sync();
        laptop.sync();
    }

    @Test
    void twoDevicesThatEachHoldOneFileFeedAThirdOne() throws Exception {
        third().sync();
        HeldChunks onPc = serve(pc, laptop);
        HeldChunks onTablet = serve(tablet, laptop);
        byte[] a = content(1, BIG);
        byte[] b = content(2, BIG);
        Files.write(pc.file("a.sav"), a);
        pc.sync.sync(pc.folder, QUIET, onPc);
        tablet.folder = tablet.record("a.sav");
        Files.write(tablet.file("b.sav"), b);
        tablet.sync.sync(tablet.folder, QUIET, onTablet);
        assertEquals(Set.of(), onPc.held(chunksOf("b.sav")));
        assertEquals(Set.of(), onTablet.held(chunksOf("a.sav")));
        serverAnswers(laptop, id -> noConnection());

        laptop.sync();

        assertArrayEquals(a, Files.readAllBytes(laptop.file("a.sav")));
        assertArrayEquals(b, Files.readAllBytes(laptop.file("b.sav")));
    }

    @Test
    void aFileComesOnlyFromADeviceThatDoesNotExcludeIt() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        third().folder = tablet.record("world.sav");
        tablet.sync();
        HeldChunks onTablet = serve(tablet, laptop);
        tablet.sync.sync(tablet.folder, QUIET, onTablet);
        serverAnswers(laptop, id -> notOnServer());
        assertTrue(laptop.sync().serverCopyIncomplete());
        assertFalse(Files.exists(laptop.file("world.sav")));

        pc.sync.sync(pc.folder, QUIET, serve(pc, laptop));

        assertFalse(laptop.sync().serverCopyIncomplete());
        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void aFileDamagedOnADeviceComesFromTheServer() throws Exception {
        byte[] save = content(1, BIG);
        byte[] other = content(2, BIG);
        HeldChunks onPc = serve(pc, laptop);
        Files.write(pc.file("world.sav"), save);
        Files.write(pc.file("other.sav"), other);
        pc.sync.sync(pc.folder, QUIET, onPc);
        // The damage keeps the size and the time, so only the content tells it.
        FileTime time = Files.getLastModifiedTime(pc.file("world.sav"));
        Files.write(pc.file("world.sav"), content(3, BIG));
        Files.setLastModifiedTime(pc.file("world.sav"), time);
        assertFalse(onPc.held(chunksOf("world.sav")).isEmpty());
        serverAnswers(laptop, id -> notOnServer());

        assertTrue(laptop.sync().serverCopyIncomplete());

        assertFalse(Files.exists(laptop.file("world.sav")));
        assertArrayEquals(other, Files.readAllBytes(laptop.file("other.sav")));
        assertEquals(Set.of(), onPc.held(chunksOf("world.sav")), "a damaged file is no longer offered");
        serverAnswers(laptop, id -> null);
        laptop.sync();
        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void aDeviceThatStopsDuringTheDownloadIsReplacedByTheServer() throws Exception {
        byte[] save = content(1, 4 * BIG);
        HeldChunks onPc = serve(pc, laptop);
        Files.write(pc.file("world.sav"), save);
        pc.sync.sync(pc.folder, QUIET, onPc);
        AtomicBoolean stopped = new AtomicBoolean();
        serverAnswers(laptop, id -> {
            if (stopped.compareAndSet(false, true)) {
                serving.forEach(PeerServer::close);
            }
            return null;
        });

        laptop.sync();

        assertTrue(stopped.get());
        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
    }

    @Test
    void aFolderWithManyFilesComesCompletelyFromAnotherDevice() throws Exception {
        for (int i = 0; i < 600; i++) {
            Path file = pc.file("world/region-" + i % 20 + "/" + i + ".dat");
            Files.createDirectories(file.getParent());
            Files.write(file, content(i, 500 + i));
        }
        Files.write(pc.file("world/big.dat"), content(1000, 3 * BIG));
        pc.sync.sync(pc.folder, QUIET, serve(pc, laptop));
        serverAnswers(laptop, id -> notOnServer());

        assertFalse(laptop.sync().serverCopyIncomplete());

        assertEquals(pc.names(), laptop.names());
        for (String name : pc.names()) {
            if (Files.isRegularFile(pc.file(name))) {
                assertArrayEquals(Files.readAllBytes(pc.file(name)), Files.readAllBytes(laptop.file(name)), name);
            }
        }
    }

    @Test
    void aChunkCutShortByAPowerLossIsDownloadedAgainFromAnotherDevice() throws Exception {
        byte[] save = content(1, BIG);
        sendFromPc("world.sav", save);
        serverAnswers(laptop, cutOffAfter(2));
        assertThrows(StatusRuntimeException.class, laptop::sync);
        Path cutShort;
        try (Stream<Path> files = Files.walk(laptop.state)) {
            cutShort = files.filter(p -> p.getFileName().toString().startsWith("chunk-")).findFirst().orElseThrow();
        }
        Files.write(cutShort, new byte[0]);
        pc.sync.sync(pc.folder, QUIET, serve(pc, laptop));
        serverAnswers(laptop, id -> notOnServer());

        // The first sync finds and removes the damaged chunk, the next one asks the other device for it.
        assertTrue(laptop.sync().serverCopyIncomplete());
        assertFalse(Files.exists(laptop.file("world.sav")));
        assertFalse(laptop.sync().serverCopyIncomplete());

        assertArrayEquals(save, Files.readAllBytes(laptop.file("world.sav")));
        assertEquals(List.of(), namesUnder(laptop.state).stream().filter(n -> n.contains("chunk-")).toList());
    }
}
