package ro.deiutzentertainment.nodefilesync.server;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.proto.EMovePhase;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.file;
import static ro.deiutzentertainment.nodefilesync.server.TestManifests.manifest;

class FolderMoverTest {

    private static final long PLENTY = Long.MAX_VALUE;

    @TempDir
    Path tmp;

    private Path files;
    private Path disk2;
    private Path source;
    private ServerState state;
    private Coordinator coordinator;
    private ServerFolderPathRules rules;

    /** Simulates the process dying at a named step. */
    private static final class Crash extends RuntimeException {
    }

    @BeforeEach
    void setUp() throws IOException {
        files = Files.createDirectories(tmp.resolve("files"));
        disk2 = Files.createDirectories(tmp.resolve("disk2"));
        rules = new ServerFolderPathRules(files, tmp.resolve("state"), Set.of(disk2));
        state = new ServerState(tmp.resolve("state"));
        coordinator = new Coordinator(state);
        ShareJoiner joiner = new ShareJoiner(state, rules, new AlertLog());
        joiner.join("Saves", "pc");
        source = files.resolve("Saves");
        Files.createDirectories(source.resolve("sub/empty"));
        Files.writeString(source.resolve("a.txt"), "alpha");
        Files.writeString(source.resolve("sub/b.bin"), "bravo");
        Files.setLastModifiedTime(source.resolve("a.txt"), FileTime.fromMillis(1_000_000_000L));
        Files.setPosixFilePermissions(source.resolve("sub/b.bin"), PosixFilePermissions.fromString("rwxr-x---"));
        Files.createSymbolicLink(source.resolve("link"), Path.of("a.txt"));
    }

    private String folderId() {
        return state.folders().getFirst().getFolderId();
    }

    private FolderMover mover(MoveCheckpoint checkpoint, long freeSpace) {
        return new FolderMover(state, coordinator, rules, p -> freeSpace, checkpoint);
    }

    private FolderMover crashingAt(String step) {
        return mover(reached -> {
            if (reached.equals(step)) {
                throw new Crash();
            }
        }, PLENTY);
    }

    @Test
    void moveCopiesEverythingSwitchesTheStateAndRemovesTheOldCopy() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), dest);

        assertEquals("alpha", Files.readString(dest.resolve("a.txt")));
        assertEquals("bravo", Files.readString(dest.resolve("sub/b.bin")));
        assertTrue(Files.isDirectory(dest.resolve("sub/empty")));
        assertEquals(folderId(), FolderMarkerFile.read(dest).orElseThrow());
        assertEquals(dest.toString(), state.folder(folderId()).orElseThrow().getPath());
        assertTrue(Files.notExists(source));
        assertTrue(state.moveJournal().isEmpty());
        assertFalse(coordinator.isMoving(folderId()));
    }

    @Test
    void moveKeepsModifiedTimeModeAndSymlinks() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), dest);

        assertEquals(1_000_000_000L, Files.getLastModifiedTime(dest.resolve("a.txt")).toMillis());
        Set<PosixFilePermission> mode = Files.getPosixFilePermissions(dest.resolve("sub/b.bin"));
        assertEquals(PosixFilePermissions.fromString("rwxr-x---"), mode);
        assertTrue(Files.isSymbolicLink(dest.resolve("link")));
        assertEquals(Path.of("a.txt"), Files.readSymbolicLink(dest.resolve("link")));
    }

    @Test
    void moveToAMountRootIsAllowed() throws Exception {
        Files.createDirectories(disk2.resolve("lost+found"));
        mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), disk2);
        assertEquals("alpha", Files.readString(disk2.resolve("a.txt")));
        assertTrue(Files.isDirectory(disk2.resolve("lost+found")));
    }

    @Test
    void nonEmptyDestinationIsRefusedBeforeCopying() throws IOException {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        Files.writeString(dest.resolve("x"), "x");
        assertThrows(FolderMoveException.class, () -> mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), dest));
        assertTrue(Files.exists(source.resolve("a.txt")));
        assertTrue(state.moveJournal().isEmpty());
    }

    @Test
    void destinationInsideTheCurrentPathIsRefused() throws IOException {
        Path dest = Files.createDirectories(source.resolve("sub/inner"));
        assertThrows(FolderMoveException.class, () -> mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), dest));
    }

    @Test
    void destinationContainingTheCurrentPathIsRefused() {
        assertThrows(FolderMoveException.class, () -> mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), files));
    }

    @Test
    void destinationOverlappingAnotherShareIsRefused() throws IOException {
        new ShareJoiner(state, rules, new AlertLog()).join("Other", "pc");
        Path dest = Files.createDirectories(files.resolve("Other/inner"));
        assertThrows(FolderMoveException.class, () -> mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), dest));
    }

    @Test
    void notEnoughFreeSpaceIsRefusedBeforeCopying() throws IOException {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertThrows(FolderMoveException.class, () -> mover(MoveCheckpoint.NONE, 3).move(folderId(), dest));
        assertTrue(Files.notExists(dest.resolve("a.txt")));
    }

    @Test
    void unknownFolderIsRefused() throws IOException {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertThrows(FolderMoveException.class, () -> mover(MoveCheckpoint.NONE, PLENTY).move("nope", dest));
    }

    @Test
    void pushesGetRetryLaterAndLocalEditsAreHeldWhileCopying() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        List<PushResult.Outcome> seen = new ArrayList<>();
        List<Boolean> held = new ArrayList<>();
        mover(step -> {
            if (step.equals(MoveCheckpoint.COPIED)) {
                held.add(coordinator.isMoving(folderId()));
                seen.add(coordinator.push(folderId(), "pc", 0, manifest(file("n.txt", "c")), id -> true).outcome());
            }
        }, PLENTY).move(folderId(), dest);
        assertEquals(List.of(PushResult.Outcome.RETRY_LATER), seen);
        assertEquals(List.of(true), held);
    }

    @Test
    void fileChangedDuringTheCopyIsCopiedAgain() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        boolean[] changed = {false};
        mover(step -> {
            if (step.equals(MoveCheckpoint.COPIED) && !changed[0]) {
                changed[0] = true;
                try {
                    Files.writeString(source.resolve("a.txt"), "alpha, edited");
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        }, PLENTY).move(folderId(), dest);
        assertEquals("alpha, edited", Files.readString(dest.resolve("a.txt")));
    }

    @Test
    void crashWhileCopyingRollsBackOnRecovery() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertThrows(Crash.class, () -> crashingAt(MoveCheckpoint.COPIED).move(folderId(), dest));
        assertEquals(EMovePhase.E_MOVE_PHASE_COPYING, state.moveJournal().orElseThrow().getPhase());

        ServerState reopened = new ServerState(tmp.resolve("state"));
        Coordinator restarted = new Coordinator(reopened);
        new FolderMover(reopened, restarted, rules, p -> PLENTY, MoveCheckpoint.NONE).recover();

        assertEquals(source.toString(), reopened.folder(folderId()).orElseThrow().getPath());
        assertEquals("alpha", Files.readString(source.resolve("a.txt")));
        assertTrue(ServerFolderPathRules.isEmptyIgnoringLostFound(dest));
        assertTrue(reopened.moveJournal().isEmpty());
    }

    @Test
    void crashAfterTheDestinationMarkerButBeforeTheSwitchRollsBack() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertThrows(Crash.class, () -> crashingAt(MoveCheckpoint.MARKER_WRITTEN).move(folderId(), dest));
        new FolderMover(state, new Coordinator(state), rules, p -> PLENTY, MoveCheckpoint.NONE).recover();
        assertEquals(source.toString(), state.folder(folderId()).orElseThrow().getPath());
        assertTrue(ServerFolderPathRules.isEmptyIgnoringLostFound(dest));
        assertEquals(folderId(), FolderMarkerFile.read(source).orElseThrow());
    }

    @Test
    void crashAfterTheSwitchResumesRemovingTheOldCopy() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertThrows(Crash.class, () -> crashingAt(MoveCheckpoint.SWITCHED).move(folderId(), dest));
        assertTrue(Files.exists(source.resolve("a.txt")));

        new FolderMover(state, new Coordinator(state), rules, p -> PLENTY, MoveCheckpoint.NONE).recover();
        assertEquals(dest.toString(), state.folder(folderId()).orElseThrow().getPath());
        assertTrue(Files.notExists(source));
        assertEquals("alpha", Files.readString(dest.resolve("a.txt")));
        assertTrue(state.moveJournal().isEmpty());
    }

    @Test
    void crashAfterTheOldMarkerIsRemovedResumesRemoval() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertThrows(Crash.class, () -> crashingAt(MoveCheckpoint.OLD_MARKER_REMOVED).move(folderId(), dest));
        assertTrue(Files.notExists(source.resolve(FolderMarkerFile.FILE_NAME)));
        new FolderMover(state, new Coordinator(state), rules, p -> PLENTY, MoveCheckpoint.NONE).recover();
        assertTrue(Files.notExists(source, LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    void recoverWithNoJournalChangesNothing() throws Exception {
        new FolderMover(state, coordinator, rules, p -> PLENTY, MoveCheckpoint.NONE).recover();
        assertTrue(Files.exists(source.resolve("a.txt")));
    }

    @Test
    void folderCanBeMovedAgainAfterARolledBackMove() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertThrows(Crash.class, () -> crashingAt(MoveCheckpoint.COPIED).move(folderId(), dest));
        Coordinator restarted = new Coordinator(state);
        new FolderMover(state, restarted, rules, p -> PLENTY, MoveCheckpoint.NONE).recover();
        new FolderMover(state, restarted, rules, p -> PLENTY, MoveCheckpoint.NONE).move(folderId(), dest);
        assertEquals(dest.toString(), state.folder(folderId()).orElseThrow().getPath());
    }

    @Test
    void movedFolderStillAcceptsPushesAfterwards() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), dest);
        assertEquals(PushResult.Outcome.ACCEPTED,
                coordinator.push(folderId(), "pc", 0, manifest(file("n.txt", "c")), id -> true).outcome());
        TServerFolder f = state.folder(folderId()).orElseThrow();
        assertEquals(dest.toString(), f.getPath());
    }

    @Test
    void aShareThatIsAlreadyBeingMovedIsRefusedWithItsOwnCode() throws Exception {
        Path dest = Files.createDirectories(files.resolve("Moved"));
        assertTrue(coordinator.beginMove(folderId()));

        FolderMoveException e = assertThrows(FolderMoveException.class,
                () -> mover(MoveCheckpoint.NONE, PLENTY).move(folderId(), dest));
        assertEquals(ErrorCode.SHARE_BEING_MOVED, e.code());
        assertTrue(Files.exists(source.resolve("a.txt")));
    }
}
