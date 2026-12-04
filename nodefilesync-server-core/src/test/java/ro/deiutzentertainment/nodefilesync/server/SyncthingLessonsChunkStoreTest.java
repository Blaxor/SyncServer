package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Chunk store behaviour for missing, repeated, damaged and malformed chunks. */
class SyncthingLessonsChunkStoreTest {

    @TempDir
    Path tmp;

    private ChunkStore store;
    private final byte[] bytes = "chunk bytes".getBytes(StandardCharsets.UTF_8);
    private final String id = ChunkStore.sha256Hex(bytes);

    @BeforeEach
    void setUp() throws Exception {
        Path files = Files.createDirectories(tmp.resolve("files"));
        store = new ChunkStore(new ServerFolderPathRules(files, tmp.resolve("state"), Set.of()), FreeSpace.DISK);
    }

    @Test
    void aMissingChunkIsNotFoundWithoutAnError() {
        assertFalse(store.has("folder", id));
        assertEquals(Optional.empty(), store.get("folder", id));
    }

    @Test
    void storingTwiceAndRemovingTwiceNeverFails() {
        assertTrue(store.put("folder", id, bytes));
        assertTrue(store.put("folder", id, bytes));
        store.remove("folder", id);
        store.remove("folder", id);
        assertFalse(store.has("folder", id));
    }

    @Test
    void aChunkWhoseBytesDoNotMatchItsIdIsRefusedOrNotReturned() throws Exception {
        assertFalse(store.put("folder", id, "other bytes".getBytes(StandardCharsets.UTF_8)));
        assertFalse(store.has("folder", id));

        assertTrue(store.put("folder", id, bytes));
        Path stored = Files.walk(tmp).filter(p -> p.getFileName().toString().equals(id)).findFirst().orElseThrow();
        Files.write(stored, "damaged".getBytes(StandardCharsets.UTF_8));
        assertEquals(Optional.empty(), store.get("folder", id));
    }

    @Test
    void malformedChunkIdsAreNeverUsedAsPaths() {
        for (String bad : new String[]{"", "../../etc/passwd", "ABC", id.toUpperCase(), id + "0", null}) {
            assertFalse(ChunkStore.isChunkId(bad));
            assertFalse(store.has("folder", bad));
            assertFalse(store.put("folder", bad, bytes));
            store.remove("folder", bad);
        }
    }
}
