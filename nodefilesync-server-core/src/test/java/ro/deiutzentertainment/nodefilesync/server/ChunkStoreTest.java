package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.apply.InsufficientDiskSpaceException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChunkStoreTest {

    @TempDir
    Path tmp;

    private ServerFolderPathRules rules;
    private ChunkStore store;

    @BeforeEach
    void setUp() throws IOException {
        rules = new ServerFolderPathRules(Files.createDirectories(tmp.resolve("files")), tmp.resolve("state"), Set.of());
        store = new ChunkStore(rules, FreeSpace.DISK);
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void storedChunkIsReturnedAndSurvivesANewStore() {
        byte[] data = bytes("hello chunk");
        String id = ChunkStore.sha256Hex(data);
        assertTrue(store.put("f1", id, data));
        assertTrue(store.has("f1", id));
        assertArrayEquals(data, new ChunkStore(rules, FreeSpace.DISK).get("f1", id).orElseThrow());
    }

    @Test
    void chunksLiveInTheReservedTemporaryFolder() {
        byte[] data = bytes("x");
        String id = ChunkStore.sha256Hex(data);
        store.put("f1", id, data);
        assertTrue(Files.isRegularFile(rules.temporaryDirectory().resolve("chunks/f1/" + id)));
    }

    @Test
    void bytesThatDoNotMatchTheIdAreRefusedAndNotStored() {
        String id = ChunkStore.sha256Hex(bytes("right"));
        assertFalse(store.put("f1", id, bytes("wrong")));
        assertFalse(store.has("f1", id));
    }

    @Test
    void malformedIdIsRefused() {
        assertFalse(store.put("f1", "../../escape", bytes("x")));
        assertFalse(store.has("f1", "../../escape"));
    }

    @Test
    void chunksAreKeptPerShare() {
        byte[] data = bytes("shared bytes");
        String id = ChunkStore.sha256Hex(data);
        store.put("f1", id, data);
        assertFalse(store.has("f2", id));
    }

    @Test
    void removedChunkIsGone() {
        byte[] data = bytes("bye");
        String id = ChunkStore.sha256Hex(data);
        store.put("f1", id, data);
        store.remove("f1", id);
        assertFalse(store.has("f1", id));
    }

    @Test
    void corruptedChunkOnDiskIsNotReturned() throws IOException {
        byte[] data = bytes("will rot");
        String id = ChunkStore.sha256Hex(data);
        store.put("f1", id, data);
        Files.writeString(rules.temporaryDirectory().resolve("chunks/f1/" + id), "rotten");
        assertTrue(store.get("f1", id).isEmpty());
    }

    @Test
    void fullDiskThrowsAndStoresNothing() {
        ChunkStore full = new ChunkStore(rules, path -> 0);
        byte[] data = bytes("no room");
        String id = ChunkStore.sha256Hex(data);
        assertThrows(InsufficientDiskSpaceException.class, () -> full.put("f1", id, data));
        assertFalse(full.has("f1", id));
    }

    @Test
    void aFileErrorInAFolderNamedWorkspaceIsNotAFullDisk() throws IOException {
        ServerFolderPathRules workspace = new ServerFolderPathRules(
                Files.createDirectories(tmp.resolve("workspace")), tmp.resolve("state"), Set.of());
        Path chunks = workspace.temporaryDirectory().resolve("chunks");
        Files.createDirectories(chunks);
        Files.writeString(chunks.resolve("f1"), "a file where the share's chunk folder should be");
        byte[] data = bytes("hello");

        assertThrows(UncheckedIOException.class, () -> new ChunkStore(workspace, FreeSpace.DISK)
                .put("f1", ChunkStore.sha256Hex(data), data));
    }

    @Test
    void chunksNotKeptAreRemovedByPrune() {
        byte[] a = bytes("keep me");
        byte[] b = bytes("drop me");
        store.put("f1", ChunkStore.sha256Hex(a), a);
        store.put("f1", ChunkStore.sha256Hex(b), b);
        store.prune("f1", Set.of(ChunkStore.sha256Hex(a)), java.time.Duration.ZERO);
        assertTrue(store.has("f1", ChunkStore.sha256Hex(a)));
        assertFalse(store.has("f1", ChunkStore.sha256Hex(b)));
    }
}
