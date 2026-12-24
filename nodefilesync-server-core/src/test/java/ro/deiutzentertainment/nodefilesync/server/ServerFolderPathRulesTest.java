package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServerFolderPathRulesTest {

    @TempDir
    Path tmp;

    private Path files;
    private Path state;
    private Path disk2;
    private ServerFolderPathRules rules;

    @BeforeEach
    void setUp() throws IOException {
        files = Files.createDirectories(tmp.resolve("files"));
        state = Files.createDirectories(tmp.resolve("state"));
        disk2 = Files.createDirectories(tmp.resolve("disk2"));
        rules = new ServerFolderPathRules(files, state, Set.of(disk2));
    }

    @Test
    void existingFolderUnderTheFilesMountIsAccepted() throws IOException {
        Path share = Files.createDirectories(files.resolve("GameSaves"));
        assertNull(rules.validate(share, List.of()));
    }

    @Test
    void missingFolderIsRefused() {
        assertNotNull(rules.validate(files.resolve("nope"), List.of()));
    }

    @Test
    void theFilesMountItselfIsRefused() {
        assertNotNull(rules.validate(files, List.of()));
    }

    @Test
    void pathOutsideAnyMountIsRefusedNamingTheFilesMount() throws IOException {
        Path outside = Files.createDirectories(tmp.resolve("layer"));
        String reason = rules.validate(outside, List.of()).reason();
        assertNotNull(reason);
        assertTrue(reason.contains(files.toString()), reason);
    }

    @Test
    void aMountRootIsAccepted() {
        assertNull(rules.validate(disk2, List.of()));
    }

    @Test
    void pathInsideAnotherMountRootIsRefused() throws IOException {
        Path inside = Files.createDirectories(disk2.resolve("sub"));
        assertNotNull(rules.validate(inside, List.of()));
    }

    @Test
    void pathContainingAnotherMountRootIsRefused() throws IOException {
        Path nestedMount = Files.createDirectories(files.resolve("outer/mnt"));
        ServerFolderPathRules withNested = new ServerFolderPathRules(files, state, Set.of(nestedMount));
        assertNotNull(withNested.validate(files.resolve("outer"), List.of()));
    }

    @Test
    void pathInsideAnotherShareIsRefused() throws IOException {
        Path share = Files.createDirectories(files.resolve("A"));
        Path inner = Files.createDirectories(share.resolve("inner"));
        assertNotNull(rules.validate(inner, List.of(share)));
    }

    @Test
    void pathContainingAnotherShareIsRefused() throws IOException {
        Path outer = Files.createDirectories(files.resolve("outer"));
        Path share = Files.createDirectories(outer.resolve("A"));
        assertNotNull(rules.validate(outer, List.of(share)));
    }

    @Test
    void pathInsideTheStateFolderIsRefused() throws IOException {
        ServerFolderPathRules stateUnderFiles = new ServerFolderPathRules(files, files.resolve("st"), Set.of());
        Path inState = Files.createDirectories(files.resolve("st/x"));
        assertNotNull(stateUnderFiles.validate(inState, List.of()));
    }

    @Test
    void pathContainingTheStateFolderIsRefused() throws IOException {
        Files.createDirectories(files.resolve("outer/st"));
        ServerFolderPathRules stateUnderFiles = new ServerFolderPathRules(files, files.resolve("outer/st"), Set.of());
        assertNotNull(stateUnderFiles.validate(files.resolve("outer"), List.of()));
    }

    @Test
    void theReservedTemporaryFolderIsRefused() throws IOException {
        Path temp = Files.createDirectories(rules.temporaryDirectory());
        assertNotNull(rules.validate(temp, List.of()));
    }

    @Test
    void emptinessIgnoresLostAndFound() throws IOException {
        Files.createDirectories(disk2.resolve("lost+found"));
        assertTrue(ServerFolderPathRules.isEmptyIgnoringLostFound(disk2));
        Files.writeString(disk2.resolve("file.txt"), "x");
        assertFalse(ServerFolderPathRules.isEmptyIgnoringLostFound(disk2));
    }

    @Test
    void hiddenFileMakesAFolderNonEmpty() throws IOException {
        Path share = Files.createDirectories(files.resolve("S"));
        Files.writeString(share.resolve(".hidden"), "x");
        assertFalse(ServerFolderPathRules.isEmptyIgnoringLostFound(share));
    }

    private static ErrorCode code(ServerFolderPathRules rules, Path candidate, Path... shares) {
        return rules.validate(candidate, List.of(shares)).code();
    }

    @Test
    void everyReasonToRefuseAPathHasItsOwnCode() throws IOException {
        Path mount = Files.createDirectories(files.resolve("outer/mount"));
        ServerFolderPathRules nested = new ServerFolderPathRules(files, state, Set.of(disk2, mount));
        Path share = Files.createDirectories(files.resolve("share"));

        assertEquals(ErrorCode.PATH_NOT_FOLDER, code(rules, files.resolve("missing")));
        assertEquals(ErrorCode.PATH_IS_FILES_ROOT, code(rules, files));
        assertEquals(ErrorCode.PATH_RESERVED, code(rules, Files.createDirectories(rules.temporaryDirectory())));
        assertEquals(ErrorCode.PATH_OVERLAPS_STATE, code(rules, state));
        assertEquals(ErrorCode.PATH_INSIDE_MOUNT, code(rules, Files.createDirectories(disk2.resolve("sub"))));
        assertEquals(ErrorCode.PATH_CONTAINS_MOUNT, code(nested, files.resolve("outer")));
        assertEquals(ErrorCode.PATH_NOT_ON_VOLUME, code(rules, Files.createDirectories(tmp.resolve("elsewhere"))));
        assertEquals(ErrorCode.PATH_OVERLAPS_SHARE,
                code(rules, Files.createDirectories(share.resolve("inner")), share));
    }

    @Test
    void aPathTheServerMayNotWriteToHasItsOwnCode() throws IOException {
        Path share = Files.createDirectories(files.resolve("read-only"));
        Files.setPosixFilePermissions(share, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assertEquals(ErrorCode.PATH_NOT_WRITABLE, code(rules, share));
        } finally {
            Files.setPosixFilePermissions(share, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }
}
