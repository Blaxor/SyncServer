package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.ShareRetired;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.file;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.manifest;

/** A device leaving a share, and the administrator ending a share for everyone. */
class ShareLeaveAndRetireTest {

    private static final Predicate<String> ALL_CHUNKS = id -> true;

    @TempDir
    Path tmp;

    private Path files;
    private ServerState state;
    private Coordinator coordinator;
    private ShareJoiner joiner;
    private ChunkStore chunks;
    private ShareRetirer retirer;
    private String id;

    @BeforeEach
    void setUp() throws IOException {
        files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        ServerFolderPathRules rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        coordinator = new Coordinator(state);
        joiner = new ShareJoiner(state, rules, new AlertLog());
        chunks = new ChunkStore(rules, FreeSpace.DISK);
        retirer = new ShareRetirer(state, coordinator, chunks, Clock.systemUTC());
        id = joiner.join("Saves", "pc").folderId();
    }

    private long push(String device, TFileMetadata... entries) {
        PushResult r = coordinator.push(id, device, coordinator.currentVersion(id), manifest(entries), ALL_CHUNKS);
        assertEquals(PushResult.Outcome.ACCEPTED, r.outcome());
        return r.newVersion();
    }

    private boolean isMember(String device) {
        return state.devices(id).getDevicesList().stream().anyMatch(d -> d.getDeviceId().equals(device));
    }

    @Test
    void leavingDropsTheDeviceFromTheMembers() {
        push("pc", file("a.txt", "c1"));
        coordinator.reportState(id, "laptop", 1, false);

        coordinator.leave(id, "laptop");

        assertFalse(isMember("laptop"));
        assertTrue(isMember("pc"));
    }

    @Test
    void leavingReleasesANoteOnlyTheLeavingDeviceWasHoldingBack() {
        TFileMetadata a = file("a.txt", "c1");
        push("pc", a);
        coordinator.reportState(id, "laptop", 1, false);
        push("pc", a.toBuilder().clearChunks().setDeleted(true).build());
        assertEquals(1, state.manifest(id).getFilesList().stream().filter(TFileMetadata::getDeleted).count());

        coordinator.leave(id, "laptop");

        assertEquals(0, state.manifest(id).getFilesList().stream().filter(TFileMetadata::getDeleted).count());
        assertTrue(coordinator.notesWaiting(id).isEmpty());
    }

    @Test
    void leavingAddsNoDeletionNoteAndKeepsTheVersion() {
        push("pc", file("a.txt", "c1"));
        coordinator.reportState(id, "laptop", 1, false);
        long version = coordinator.currentVersion(id);

        coordinator.leave(id, "laptop");

        assertEquals(version, coordinator.currentVersion(id));
        assertEquals(1, state.manifest(id).getFilesCount());
        assertFalse(state.manifest(id).getFiles(0).getDeleted());
    }

    @Test
    void leavingAnUnknownShareChangesNothing() {
        coordinator.leave("11111111-2222-4333-8444-555555555555", "laptop");

        assertEquals(1, state.folders().size());
    }

    @Test
    void endingAShareRemovesItFromTheListKeepsItsFilesAndRemembersTheId() throws IOException {
        Files.writeString(files.resolve("Saves/a.txt"), "alpha");

        assertTrue(retirer.retire(id));

        assertTrue(state.folders().isEmpty());
        assertTrue(state.isRetired(id));
        assertEquals("alpha", Files.readString(files.resolve("Saves/a.txt")));
        assertEquals(id, FolderMarkerFile.read(files.resolve("Saves")).orElseThrow());
    }

    @Test
    void aRetiredIdIsNeverUsedAgain() {
        retirer.retire(id);

        JoinResult again = joiner.join("Other", "pc", id);

        assertEquals(new Refusal(ErrorCode.SHARE_ENDED, ShareRetired.DESCRIPTION), again.refusal());
        assertTrue(state.folders().isEmpty());
    }

    @Test
    void theNameIsSharedAgainAsANewShareOnceTheKeptFilesAreMovedAway() throws IOException {
        Files.writeString(files.resolve("Saves/a.txt"), "alpha");
        retirer.retire(id);

        assertTrue(joiner.join("Saves", "pc").refusal() != null);

        Files.delete(files.resolve("Saves/a.txt"));
        Files.delete(files.resolve("Saves/" + FolderMarkerFile.FILE_NAME));
        JoinResult fresh = joiner.join("Saves", "pc");
        assertNull(fresh.refusal());
        assertNotEquals(id, fresh.folderId());
        assertEquals(0, state.manifest(fresh.folderId()).getFilesCount());
    }

    @Test
    void endingAShareIsRefusedWhileItIsBeingMoved() {
        assertTrue(coordinator.beginMove(id));

        assertFalse(retirer.retire(id));
        assertFalse(state.isRetired(id));

        coordinator.endMove(id);
        assertTrue(retirer.retire(id));
    }

    @Test
    void endingAShareRemovesItsWaitingChunks() {
        byte[] data = "chunk".getBytes(StandardCharsets.UTF_8);
        String chunkId = ChunkStore.sha256Hex(data);
        chunks.put(id, chunkId, data);

        retirer.retire(id);

        assertFalse(chunks.has(id, chunkId));
    }

    @Test
    void endingAnUnknownShareDoesNothing() {
        assertFalse(retirer.retire("11111111-2222-4333-8444-555555555555"));
        assertFalse(state.isRetired("11111111-2222-4333-8444-555555555555"));
    }
}
