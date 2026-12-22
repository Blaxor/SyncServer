package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareWriterDeletionTest {

    private static final String FOLDER_ID = "0f8fad5b-d9cb-469f-a165-70867728950e";

    @TempDir
    Path tmp;

    private Path device;
    private Path share;
    private ServerState state;
    private ChunkStore store;
    private ShareWriter writer;

    @BeforeEach
    void setUp() throws IOException {
        device = Files.createDirectories(tmp.resolve("device"));
        Path files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        ServerFolderPathRules rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        AlertLog alerts = new AlertLog();
        new ShareJoiner(state, rules, alerts).join("Saves", "pc", FOLDER_ID);
        share = files.resolve("Saves");
        store = new ChunkStore(rules, FreeSpace.DISK);
        writer = new ShareWriter(state, new ServerIndex(state), store, new Coordinator(state), rules, alerts,
                path -> new AtomicLong(Long.MAX_VALUE).get());
    }

    private TMetadata publish() throws IOException {
        TMetadata scanned = new ManifestBuilder(device).build();
        for (TFileMetadata f : scanned.getFilesList()) {
            if (f.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE) {
                byte[] bytes = Files.readAllBytes(device.resolve(Coordinator.relativePath(f)));
                long offset = 0;
                for (TFileChunkMetadata c : f.getChunksList()) {
                    store.put(FOLDER_ID, c.getId(), java.util.Arrays.copyOfRange(bytes, (int) offset,
                            (int) (offset + c.getLength())));
                    offset += c.getLength();
                }
            }
        }
        TMetadata next = scanned.toBuilder().setId(FOLDER_ID)
                .setVersion(state.manifest(FOLDER_ID).getVersion() + 1).build();
        state.putManifest(FOLDER_ID, next);
        return next;
    }

    private void noteFor(String path, TMetadata published) {
        TMetadata.Builder next = state.manifest(FOLDER_ID).toBuilder().clearFiles();
        for (TFileMetadata f : published.getFilesList()) {
            next.addFiles(Coordinator.relativePath(f).equals(path)
                    ? f.toBuilder().clearChunks().setDeleted(true).setDeletedBy("pc").setDeletedInVersion(2).build()
                    : f);
        }
        state.putManifest(FOLDER_ID, next.setVersion(2).build());
    }

    @Test
    void aDeletionNoteRemovesTheFileFromTheShare() throws IOException {
        Files.writeString(device.resolve("a.txt"), "aaaa");
        Files.writeString(device.resolve("b.txt"), "bbbb");
        TMetadata published = publish();
        writer.materialize(FOLDER_ID);
        assertTrue(Files.exists(share.resolve("a.txt")));

        noteFor("a.txt", published);
        writer.materialize(FOLDER_ID);

        assertFalse(Files.exists(share.resolve("a.txt")));
        assertTrue(Files.exists(share.resolve("b.txt")));
    }

    @Test
    void aFileThatDiffersFromTheNotedVersionStaysInTheShare() throws IOException {
        Files.writeString(device.resolve("a.txt"), "aaaa");
        TMetadata published = publish();
        writer.materialize(FOLDER_ID);
        Files.writeString(share.resolve("a.txt"), "edited on the server");
        new ServerIndex(state).rescan(FOLDER_ID);

        noteFor("a.txt", published);
        writer.materialize(FOLDER_ID);

        assertTrue(Files.exists(share.resolve("a.txt")));
    }

    @Test
    void aFolderIsRemovedOnlyOnceItIsEmpty() throws IOException {
        Files.createDirectories(device.resolve("sub"));
        Files.writeString(device.resolve("sub/b.txt"), "bbbb");
        TMetadata published = publish();
        writer.materialize(FOLDER_ID);

        noteFor("sub", published);
        writer.materialize(FOLDER_ID);
        assertTrue(Files.exists(share.resolve("sub/b.txt")));

        TMetadata.Builder both = state.manifest(FOLDER_ID).toBuilder().clearFiles();
        for (TFileMetadata f : state.manifest(FOLDER_ID).getFilesList()) {
            both.addFiles(f.getDeleted() ? f : f.toBuilder().clearChunks().setDeleted(true).setDeletedInVersion(2).build());
        }
        state.putManifest(FOLDER_ID, both.build());
        writer.materialize(FOLDER_ID);

        assertFalse(Files.exists(share.resolve("sub")));
    }

    @Test
    void aDeletedFileNoLongerCountsAsHeldByTheShare() throws IOException {
        Files.writeString(device.resolve("a.txt"), "aaaa");
        TMetadata published = publish();
        String chunk = published.getFiles(0).getChunks(0).getId();
        writer.materialize(FOLDER_ID);
        assertTrue(writer.filesHoldChunk(FOLDER_ID, chunk));

        noteFor("a.txt", published);
        writer.materialize(FOLDER_ID);

        assertFalse(writer.filesHoldChunk(FOLDER_ID, chunk));
    }

    @Test
    void aNoteForAFileTheShareNeverHadChangesNothing() throws IOException {
        Files.writeString(device.resolve("a.txt"), "aaaa");
        TMetadata published = publish();

        noteFor("a.txt", published);
        ShareWriter.Result r = writer.materialize(FOLDER_ID);

        assertTrue(r.complete());
        assertFalse(Files.exists(share.resolve("a.txt")));
    }
}
