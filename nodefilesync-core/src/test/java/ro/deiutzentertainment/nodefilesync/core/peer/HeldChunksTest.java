package ro.deiutzentertainment.nodefilesync.core.peer;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.chunk.Chunk;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

@Timeout(20)
class HeldChunksTest {

    @TempDir
    Path tmp;

    private final AtomicInteger rescans = new AtomicInteger();
    private final HeldChunks held = new HeldChunks(rescans::incrementAndGet);

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static String id(String text) {
        return Chunk.idOf(bytes(text));
    }

    /** Writes a file made of the given chunks and describes it as a scan does. */
    private HeldChunks.HeldFile file(String name, String... parts) throws Exception {
        Path file = tmp.resolve(name);
        Files.writeString(file, String.join("", parts));
        List<TFileChunkMetadata> chunks = new ArrayList<>();
        for (String part : parts) {
            chunks.add(TFileChunkMetadata.newBuilder().setId(id(part)).setLength(part.length()).build());
        }
        return new HeldChunks.HeldFile(file, Files.size(file), Files.getLastModifiedTime(file).toMillis(), chunks);
    }

    private Path staged(String text) throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("staged"));
        Path chunk = Files.writeString(dir.resolve("chunk-" + id(text)), text);
        held.addStaged(id(text), chunk);
        return chunk;
    }

    private void assertServed(String text) {
        assertArrayEquals(bytes(text), held.read(id(text)).orElseThrow());
    }

    @Test
    void everyChunkOfAScannedFileIsServed() throws Exception {
        held.replaceFiles(List.of(file("a", "one", "three", "two")));

        assertServed("one");
        assertServed("three");
        assertServed("two");
    }

    @Test
    void onlyTheChunksHeldAreNamed() throws Exception {
        held.replaceFiles(List.of(file("a", "one", "two")));

        assertEquals(Set.of(id("one")), held.held(List.of(id("one"), id("other"))));
        assertEquals(Optional.empty(), held.read(id("other")));
        assertEquals(0, rescans.get());
    }

    @Test
    void aNewScanReplacesTheFilesOfTheLastOne() throws Exception {
        held.replaceFiles(List.of(file("a", "one")));
        held.replaceFiles(List.of(file("b", "two")));

        assertEquals(Set.of(id("two")), held.held(List.of(id("one"), id("two"))));
    }

    @Test
    void aFileAddedAfterTheScanIsServed() throws Exception {
        held.replaceFiles(List.of(file("a", "one")));
        held.addFile(file("b", "two"));

        assertServed("one");
        assertServed("two");
    }

    @Test
    void aDownloadedChunkIsServedBeforeItsFileIsComplete() throws Exception {
        staged("part");

        assertServed("part");
    }

    @Test
    void aNewScanKeepsTheDownloadedChunks() throws Exception {
        staged("part");
        held.replaceFiles(List.of(file("a", "one")));

        assertServed("part");
        assertServed("one");
    }

    @Test
    void aFileWithAnotherTimeIsWithdrawnAndScannedAgain() throws Exception {
        HeldChunks.HeldFile file = file("a", "one", "two");
        held.replaceFiles(List.of(file, file("b", "three")));
        Files.setLastModifiedTime(file.path(), FileTime.fromMillis(file.modifiedMillis() - 60_000));

        assertEquals(Optional.empty(), held.read(id("one")));
        assertEquals(Set.of(id("three")), held.held(List.of(id("one"), id("two"), id("three"))));
        assertEquals(1, rescans.get());
    }

    @Test
    void aChangedFileIsScannedAgainOnlyOnce() throws Exception {
        HeldChunks.HeldFile file = file("a", "one", "two");
        held.replaceFiles(List.of(file));
        Files.writeString(file.path(), "something longer");

        assertEquals(Optional.empty(), held.read(id("one")));
        assertEquals(Optional.empty(), held.read(id("two")));
        assertEquals(1, rescans.get());
    }

    @Test
    void contentThatChangedWithoutANewTimeIsNotServed() throws Exception {
        HeldChunks.HeldFile file = file("a", "one", "two");
        held.replaceFiles(List.of(file));
        Files.writeString(file.path(), "oneTWO");
        Files.setLastModifiedTime(file.path(), FileTime.fromMillis(file.modifiedMillis()));

        assertEquals(Optional.empty(), held.read(id("two")));
        assertEquals(Set.of(), held.held(List.of(id("one"))));
        assertEquals(1, rescans.get());
    }

    @Test
    void aDeletedFileIsNotServed() throws Exception {
        HeldChunks.HeldFile file = file("a", "one");
        held.replaceFiles(List.of(file));
        Files.delete(file.path());

        assertEquals(Optional.empty(), held.read(id("one")));
        assertEquals(1, rescans.get());
    }

    @Test
    void aDamagedDownloadedChunkIsWithdrawnWithoutAScan() throws Exception {
        Path chunk = staged("part");
        Files.writeString(chunk, "PART");

        assertEquals(Optional.empty(), held.read(id("part")));
        assertEquals(Set.of(), held.held(List.of(id("part"))));
        assertEquals(0, rescans.get());
    }

    @Test
    void releasedChunksAreNotServedAnyMore() throws Exception {
        Path chunk = staged("part");
        held.addFile(file("a", "one"));

        held.releaseStaged(chunk.getParent());

        assertEquals(Set.of(id("one")), held.held(List.of(id("part"), id("one"))));
    }

    @Test
    void aChunkMovedIntoItsFileStaysServedAfterTheRelease() throws Exception {
        Path chunk = staged("part");
        held.addFile(file("a", "part"));

        held.releaseStaged(chunk.getParent());

        assertServed("part");
    }

    @Test
    void theReleaseWaitsForAReadInProgress() throws Exception {
        Path chunk = staged("part");
        AtomicBoolean released = new AtomicBoolean();
        Thread release = new Thread(() -> {
            held.releaseStaged(chunk.getParent());
            released.set(true);
        });

        byte[] read = held.whileReading(() -> {
            release.start();
            while (release.getState() != Thread.State.WAITING) {
                Thread.onSpinWait();
            }
            assertFalse(released.get());
            return bytes("done");
        });

        release.join();
        assertArrayEquals(bytes("done"), read);
        assertEquals(Set.of(), held.held(List.of(id("part"))));
    }
}
