package ro.deiutzentertainment.nodefilesync.server.cli;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.server.AlertLog;
import ro.deiutzentertainment.nodefilesync.server.ServerFolderPathRules;
import ro.deiutzentertainment.nodefilesync.server.ServerState;
import ro.deiutzentertainment.nodefilesync.server.ShareJoiner;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static ro.deiutzentertainment.nodefilesync.server.cli.AdminTestSupport.admin;

/** {@code admin folder unshare}: asks first, ends the share on every device and keeps every file. */
class AdminUnshareTest {

    @TempDir
    Path tmp;

    private Path state;
    private Path files;
    private String id;
    private final InputStream originalIn = System.in;

    @BeforeEach
    void setUp() throws Exception {
        state = Files.createDirectories(tmp.resolve("state"));
        files = Files.createDirectories(tmp.resolve("files"));
        AdminExecution.lockWait = Duration.ofMillis(300);
        id = new ShareJoiner(new ServerState(state), new ServerFolderPathRules(files, state, Set.of()), new AlertLog())
                .join("Saves", "pc").folderId();
        Files.writeString(files.resolve("Saves/a.txt"), "alpha");
    }

    @AfterEach
    void tearDown() {
        System.setIn(originalIn);
        AdminExecution.lockWait = StateLock.DEFAULT_WAIT;
    }

    private void answer(String line) {
        System.setIn(new ByteArrayInputStream((line + "\n").getBytes()));
    }

    private boolean shared() {
        return new ServerState(state).folder(id).isPresent();
    }

    @Test
    void unsharingWithYesEndsTheShareAndKeepsTheFiles() throws Exception {
        AdminTestSupport.Result r = admin(state, files, "admin", "folder", "unshare", "saves", "--yes");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("ended sharing of Saves"), r.stdout());
        assertFalse(shared());
        assertTrue(new ServerState(state).isRetired(id));
        assertEquals("alpha", Files.readString(files.resolve("Saves/a.txt")));
    }

    @Test
    void unsharingAsksFirstAndAYesGoesAhead() {
        answer("y");

        AdminTestSupport.Result r = admin(state, files, "admin", "folder", "unshare", "Saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(r.stdout().contains("End sharing of 'Saves' on every device?"), r.stdout());
        assertFalse(shared());
    }

    @Test
    void anythingButYesCancelsAndChangesNothing() {
        answer("n");

        AdminTestSupport.Result r = admin(state, files, "admin", "folder", "unshare", "Saves");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("cancelled"), r.stderr());
        assertTrue(shared());
    }

    @Test
    void unsharingAnUnknownShareFails() {
        AdminTestSupport.Result r = admin(state, files, "admin", "folder", "unshare", "Nope", "--yes");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no share named Nope"), r.stderr());
        assertTrue(shared());
    }
}
