package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** Share creation and registry rules on the server. */
class SyncthingLessonsServerShareSetupTest {

    private static final String ID_ONE = "0f8fad5b-d9cb-469f-a165-70867728950e";
    private static final String ID_TWO = "1b4e28ba-2fa1-41d2-883f-0016d3cca427";

    @TempDir
    Path tmp;

    private Path files;
    private ServerState state;
    private ServerFolderPathRules rules;
    private AlertLog alerts;
    private ShareJoiner joiner;

    @BeforeEach
    void setUp() throws IOException {
        files = Files.createDirectories(tmp.resolve("files"));
        state = new ServerState(tmp.resolve("state"));
        rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of());
        alerts = new AlertLog();
        joiner = new ShareJoiner(state, rules, alerts);
    }

    private long entriesIn(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.count();
        }
    }

    @Test
    void nameDifferingOnlyInCaseIsRefusedAndTheFirstShareStays() throws IOException {
        assertNull(joiner.join("Saves", "pc", ID_ONE).refusal());

        JoinResult second = joiner.join("saves", "pc", ID_TWO);

        assertNotNull(second.refusal());
        assertEquals(1, state.folders().size());
        assertEquals("Saves", state.folders().get(0).getName());
        assertEquals(1, entriesIn(files));
    }

    @Test
    void askingAgainForTheSameIdKeepsTheExistingShareUnchanged() {
        joiner.join("Saves", "pc", ID_ONE);

        JoinResult again = joiner.join("Other name", "pc", ID_ONE);

        assertNull(again.refusal());
        assertEquals(ID_ONE, again.folderId());
        assertEquals(1, state.folders().size());
        assertEquals("Saves", state.folders().get(0).getName());
    }

    @Test
    void idThatIsNotACanonicalUuidIsRefusedAndRegistersNothing() throws IOException {
        for (String id : List.of("../evil", "abc", "", "0F8FAD5B-D9CB-469F-A165-70867728950E", ID_ONE + "/x")) {
            assertNotNull(joiner.join("Saves", "pc", id).refusal(), id);
        }
        assertTrue(state.folders().isEmpty());
        assertEquals(0, entriesIn(files));
    }

    @Test
    void shareNamesWithDotPartsOrAbsolutePathsAreRefusedBeforeAnyPathIsBuilt() throws IOException {
        for (String name : List.of("..", "../x", ".", "/abs", "\\abs", "x/../y", "x\\..\\y", "x/./y")) {
            assertNotNull(joiner.join(name, "pc", ID_ONE).refusal(), name);
        }
        assertTrue(state.folders().isEmpty());
        assertEquals(0, entriesIn(files));
        assertTrue(Files.notExists(tmp.resolve("x")));
    }

    @Test
    void folderIdWithPathPartsCannotReachOutsideTheSharesStateFolder() {
        assertThrows(IllegalArgumentException.class, () -> state.manifest("../escape"));
        assertThrows(IllegalArgumentException.class, () -> state.devices("a/../../escape"));
    }

    @Test
    void aRelativeCandidatePathIsNeverTakenAsInsideTheFilesMount() throws IOException {
        Files.createDirectories(files.resolve("Saves"));

        assertNotNull(rules.validate(Path.of("Saves"), List.of()));
        assertNotNull(rules.validate(Path.of("..", "files", "Saves", "x"), List.of()));
    }

    @Test
    void emptyShareNameIsRefusedInsteadOfFallingBackToTheFilesMount() throws IOException {
        JoinResult r = joiner.join("", "pc", ID_ONE);

        assertNotNull(r.refusal());
        assertTrue(state.folders().isEmpty());
        assertEquals(0, entriesIn(files));
        assertEquals(1, alerts.list().size());
    }

    @Test
    void readOnlyShareFolderIsRefusedAtSetupWithAClearReason() throws IOException {
        Path root = Files.createDirectories(files.resolve("Saves"));
        Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assumeFalse(Files.isWritable(root), "running as a user that ignores permissions");

            JoinResult r = joiner.join("Saves", "pc", ID_ONE);

            assertNotNull(r.refusal());
            assertTrue(r.refusal().contains("not writable"), r.refusal());
            assertTrue(state.folders().isEmpty());
        } finally {
            Files.setPosixFilePermissions(root, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void pathOutsideEveryMountedVolumeIsRefusedNamingTheFilesMount() throws IOException {
        Path outside = Files.createDirectories(tmp.resolve("elsewhere/share"));

        String reason = rules.validate(outside, List.of());

        assertNotNull(reason);
        assertTrue(reason.contains(files.toString()), reason);
    }

    @Test
    void sharesInsideOrAroundAnExistingShareAreRefused() throws IOException {
        joiner.join("Saves", "pc", ID_ONE);
        Path share = files.resolve("Saves");
        Path inner = Files.createDirectories(share.resolve("inner"));

        assertNotNull(rules.validate(inner, List.of(share)));
        assertNotNull(rules.validate(share, List.of(inner)));
    }

    @Disabled("Bug: a plain file where the share folder should be makes share creation throw instead of refusing with a reason")
    @Test
    void shareRootThatIsAPlainFileIsRefusedWithoutRegisteringAnything() throws IOException {
        Files.writeString(files.resolve("Saves"), "not a folder");

        JoinResult r = joiner.join("Saves", "pc", ID_ONE);

        assertNotNull(r.refusal());
        assertTrue(state.folders().isEmpty());
        assertEquals("not a folder", Files.readString(files.resolve("Saves")));
    }

    @Test
    void newShareRootHoldsTheMarkerWithTheFolderId() throws IOException {
        joiner.join("Saves", "pc", ID_ONE);

        TServerFolder folder = state.folder(ID_ONE).orElseThrow();
        assertEquals(files.resolve("Saves").toString(), folder.getPath());
        assertTrue(Files.isRegularFile(files.resolve("Saves").resolve(FolderMarkerFile.FILE_NAME)));
        assertEquals(ID_ONE, FolderMarkerFile.read(files.resolve("Saves")).orElseThrow());
    }

    @Test
    void sharesAndManifestsSurviveAServerRestart() {
        joiner.join("Saves", "pc", ID_ONE);
        joiner.join("Photos", "pc", ID_TWO);

        ServerState restarted = new ServerState(tmp.resolve("state"));

        assertEquals(2, restarted.folders().size());
        assertEquals(ID_ONE, restarted.manifest(ID_ONE).getId());
        assertEquals("Photos", restarted.folder(ID_TWO).orElseThrow().getName());
    }

    @Test
    void missingStateFolderIsCreatedOnFirstWrite() {
        ServerState fresh = new ServerState(tmp.resolve("not/yet/there"));
        assertTrue(fresh.folders().isEmpty());

        fresh.putFolder(TServerFolder.newBuilder().setFolderId(ID_ONE).setName("Saves")
                .setPath(files.resolve("Saves").toString()).build());

        assertEquals(1, fresh.folders().size());
        assertTrue(Files.isRegularFile(tmp.resolve("not/yet/there/folders.pb")));
    }

    @Test
    void configuredFilesMountReplacesTheDefaultEverywhere() throws IOException {
        Path custom = Files.createDirectories(tmp.resolve("custom-root"));
        ServerFolderPathRules customRules = new ServerFolderPathRules(custom, tmp.resolve("state"), Set.of());
        ShareJoiner customJoiner = new ShareJoiner(state, customRules, alerts);

        assertNull(customJoiner.join("Saves", "pc", ID_ONE).refusal());

        assertEquals(custom.resolve("Saves").toString(), state.folder(ID_ONE).orElseThrow().getPath());
        assertEquals(custom.resolve(ServerFolderPathRules.TEMP_DIR_NAME), customRules.temporaryDirectory());
        assertEquals(0, entriesIn(files));
    }
}
