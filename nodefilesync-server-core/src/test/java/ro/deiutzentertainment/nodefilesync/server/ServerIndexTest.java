package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerIndexTest {

    @TempDir
    Path tmp;

    private ServerState state;
    private ServerIndex index;
    private String folderId;
    private Path folder;

    @BeforeEach
    void setUp() throws IOException {
        Path files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        ShareJoiner joiner = new ShareJoiner(state,
                new ServerFolderPathRules(files, tmp.resolve("state"), Set.of()), new AlertLog());
        folderId = joiner.join("Saves", "pc").folderId();
        folder = files.resolve("Saves");
        Files.writeString(folder.resolve("a.txt"), "alpha");
        index = new ServerIndex(state);
    }

    private static List<String> paths(TMetadata m) {
        List<String> out = new ArrayList<>();
        m.getFilesList().forEach(f -> out.add(Coordinator.relativePath(f)));
        return out;
    }

    @Test
    void missingIndexIsRebuiltFromTheFilesWithoutTheMarker() {
        assertEquals(List.of("a.txt"), paths(index.loadOrRebuild(folderId)));
        assertTrue(Files.exists(state.indexFile(folderId)));
    }

    @Test
    void corruptIndexIsRebuilt() throws IOException {
        Files.createDirectories(state.indexFile(folderId).getParent());
        Files.write(state.indexFile(folderId), new byte[]{0x0A, (byte) 0xFF});
        assertEquals(List.of("a.txt"), paths(index.loadOrRebuild(folderId)));
    }

    @Test
    void storedIndexIsUsedUntilARescan() throws IOException {
        index.loadOrRebuild(folderId);
        Files.writeString(folder.resolve("b.txt"), "bravo");
        assertEquals(List.of("a.txt"), paths(new ServerIndex(state).loadOrRebuild(folderId)));
        assertEquals(List.of("a.txt", "b.txt"), paths(index.rescan(folderId)));
        assertEquals(List.of("a.txt", "b.txt"), paths(new ServerIndex(state).loadOrRebuild(folderId)));
    }

    @Test
    void unknownFolderIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> index.loadOrRebuild("nope"));
    }
}
