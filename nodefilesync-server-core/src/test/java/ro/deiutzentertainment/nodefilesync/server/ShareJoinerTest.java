package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShareJoinerTest {

    @TempDir
    Path tmp;

    private Path files;
    private ServerState state;
    private AlertLog alerts;
    private ShareJoiner joiner;

    @BeforeEach
    void setUp() throws IOException {
        files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        alerts = new AlertLog();
        joiner = new ShareJoiner(state, new ServerFolderPathRules(files, tmp.resolve("state"), Set.of()), alerts);
    }

    @Test
    void newShareIsJoinedIntoAnEmptyFolderUnderTheRoot() throws IOException {
        JoinResult r = joiner.join("GameSaves", "pc");
        assertNull(r.refusal());
        Path folder = files.resolve("GameSaves");
        assertTrue(Files.isDirectory(folder));
        assertEquals(r.folderId(), FolderMarkerFile.read(folder).orElseThrow());
        assertEquals(folder.toString(), state.folder(r.folderId()).orElseThrow().getPath());
        assertEquals(0, state.manifest(r.folderId()).getVersion());
    }

    @Test
    void existingEmptyFolderIsJoined() throws IOException {
        Files.createDirectories(files.resolve("GameSaves"));
        assertNull(joiner.join("GameSaves", "pc").refusal());
    }

    @Test
    void nonEmptyFolderRefusesTheShareTellsTheDeviceAndRaisesAnAlert() throws IOException {
        Files.createDirectories(files.resolve("GameSaves"));
        Files.writeString(files.resolve("GameSaves/left-over.txt"), "kept by unshare");
        JoinResult r = joiner.join("GameSaves", "pc");
        assertNotNull(r.refusal());
        assertTrue(state.folders().isEmpty());
        assertEquals(1, alerts.list().size());
        assertTrue(alerts.list().getFirst().message().contains("pc"));
    }

    @Test
    void invalidNameIsRefusedWithAnAlertAndCreatesNothing() {
        JoinResult r = joiner.join(".hidden", "pc");
        assertNotNull(r.refusal());
        assertTrue(Files.notExists(files.resolve(".hidden")));
        assertEquals(1, alerts.list().size());
    }

    @Test
    void nameTakenIgnoringCaseIsRefused() {
        assertNull(joiner.join("GameSaves", "pc").refusal());
        assertNotNull(joiner.join("GAMESAVES", "laptop").refusal());
        assertEquals(1, state.folders().size());
    }

    @Test
    void nameIsStoredInNfcForm() {
        JoinResult r = joiner.join("café", "pc");
        assertEquals("café", state.folder(r.folderId()).orElseThrow().getName());
        assertTrue(Files.isDirectory(files.resolve("café")));
    }

    @Test
    void shareIsCreatedUnderTheIdTheDeviceChose() throws IOException {
        String id = "0f8fad5b-d9cb-469f-a165-70867728950e";
        JoinResult r = joiner.join("GameSaves", "pc", id);
        assertEquals(id, r.folderId());
        assertEquals(id, FolderMarkerFile.read(files.resolve("GameSaves")).orElseThrow());
    }

    @Test
    void askingAgainForAnExistingIdSucceedsAndChangesNothing() {
        String id = "0f8fad5b-d9cb-469f-a165-70867728950e";
        joiner.join("GameSaves", "pc", id);
        JoinResult again = joiner.join("GameSaves", "pc", id);
        assertNull(again.refusal());
        assertEquals(id, again.folderId());
        assertEquals(1, state.folders().size());
        assertTrue(alerts.list().isEmpty());
    }

    @Test
    void idThatIsNotAUuidIsRefused() {
        assertNotNull(joiner.join("GameSaves", "pc", "../../etc").refusal());
        assertTrue(state.folders().isEmpty());
        assertTrue(Files.notExists(files.resolve("GameSaves")));
    }

    @Test
    void eachShareGetsItsOwnId() {
        JoinResult a = joiner.join("A", "pc");
        JoinResult b = joiner.join("B", "pc");
        assertTrue(!a.folderId().equals(b.folderId()));
        assertEquals(2, new ServerState(tmp.resolve("state")).folders().size());
    }

    @Test
    void deepNameIsJoinedIntoNestedFoldersUnderTheRoot() throws IOException {
        JoinResult r = joiner.join("project/clients/acme", "pc");
        assertNull(r.refusal());
        Path folder = files.resolve("project").resolve("clients").resolve("acme");
        assertEquals(r.folderId(), FolderMarkerFile.read(folder).orElseThrow());
        assertEquals("project/clients/acme", state.folder(r.folderId()).orElseThrow().getName());
        assertEquals(folder.toString(), state.folder(r.folderId()).orElseThrow().getPath());
    }

    @Test
    void backslashNameIsStoredWithSlash() {
        JoinResult r = joiner.join("project\\in-sky", "pc");
        assertEquals("project/in-sky", state.folder(r.folderId()).orElseThrow().getName());
    }

    @Test
    void twoSharesCanSitSideBySideInOneGroup() {
        assertNull(joiner.join("saves/rimworld", "pc").refusal());
        assertNull(joiner.join("saves/minecraft", "pc").refusal());
        assertEquals(2, state.folders().size());
    }

    @Test
    void nameInsideAnExistingShareIsRefusedAndCreatesNothing() {
        joiner.join("saves/rimworld", "pc");
        JoinResult r = joiner.join("saves/rimworld/save1", "pc");
        assertNotNull(r.refusal());
        assertEquals(1, state.folders().size());
        assertTrue(Files.notExists(files.resolve("saves/rimworld/save1")));
        assertEquals(1, alerts.list().size());
    }

    @Test
    void nameContainingAnExistingShareIsRefused() {
        joiner.join("saves/rimworld", "pc");
        assertNotNull(joiner.join("saves", "pc").refusal());
        assertEquals(1, state.folders().size());
    }

    @Test
    void nonEmptyDeepFolderRefusesTheShare() throws IOException {
        Files.createDirectories(files.resolve("project/in-sky"));
        Files.writeString(files.resolve("project/in-sky/left-over.txt"), "kept");
        assertNotNull(joiner.join("project/in-sky", "pc").refusal());
        assertTrue(state.folders().isEmpty());
    }

    @Test
    void everyReasonToRefuseANewShareHasItsOwnCode() throws IOException {
        String endedId = "0f8fad5b-d9cb-469f-a165-70867728950e";
        joiner.join("Ended", "pc", endedId);
        new Coordinator(state).retire(endedId, 1);
        joiner.join("Taken", "pc");
        Files.writeString(files.resolve("AFile"), "x");
        Files.writeString(Files.createDirectories(files.resolve("Full")).resolve("old.txt"), "x");

        assertEquals(ErrorCode.SHARE_ID_INVALID, joiner.join("New", "pc", "not-an-id").refusal().code());
        assertEquals(ErrorCode.SHARE_ENDED, joiner.join("New", "pc", endedId).refusal().code());
        assertEquals(ErrorCode.SHARE_NAME_TAKEN, joiner.join("taken", "pc").refusal().code());
        assertEquals(ErrorCode.SHARE_NAME_DOT, joiner.join(".hidden", "pc").refusal().code());
        assertEquals(ErrorCode.SERVER_FOLDER_IS_FILE, joiner.join("AFile", "pc").refusal().code());
        assertEquals(ErrorCode.SERVER_FOLDER_NOT_EMPTY, joiner.join("Full", "pc").refusal().code());
    }
}
