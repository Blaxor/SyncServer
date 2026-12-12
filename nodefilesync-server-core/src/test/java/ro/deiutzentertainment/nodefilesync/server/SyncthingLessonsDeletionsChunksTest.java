package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Deletion lessons: cleaning up chunks never removes one a manifest still refers to or one that is arriving. */
class SyncthingLessonsDeletionsChunksTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private ServerFolderPathRules rules;
    private ChunkStore store;

    @BeforeEach
    void setUp() throws IOException {
        Path files = Files.createDirectories(tmp.resolve("files"));
        rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        store = new ChunkStore(rules, path -> Long.MAX_VALUE);
    }

    private String put(String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        String id = ChunkStore.sha256Hex(bytes);
        store.put(FOLDER_ID, id, bytes);
        return id;
    }

    private void age(String id) throws IOException {
        Path chunk = rules.temporaryDirectory().resolve("chunks").resolve(FOLDER_ID).resolve(id);
        Files.setLastModifiedTime(chunk, FileTime.fromMillis(System.currentTimeMillis() - 3_600_000));
    }

    @Test
    void pruningKeepsEveryChunkAManifestStillRefersToAndEveryChunkThatIsStillArriving() throws Exception {
        String referenced = put("referenced and old");
        String unreferenced = put("unreferenced and old");
        String arriving = put("unreferenced but just stored");
        age(referenced);
        age(unreferenced);

        store.prune(FOLDER_ID, Set.of(referenced), Duration.ofMinutes(10));

        assertTrue(store.get(FOLDER_ID, referenced).isPresent());
        assertTrue(store.get(FOLDER_ID, arriving).isPresent());
        assertFalse(store.get(FOLDER_ID, unreferenced).isPresent());
    }
}
