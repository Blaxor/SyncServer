package ro.deiutzentertainment.nodefilesync.cli.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Telling the sync's own writes from the person's. */
class OwnWritesTest {

    @TempDir
    Path root;

    private void write(String relative, String text, long mtime) throws Exception {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.fromMillis(mtime));
    }

    @Test
    void aFileTheSyncWroteCountsAsOwnWhileItIsUnchanged() throws Exception {
        OwnWrites own = new OwnWrites(root);
        write("a.txt", "one", 1_000_000);
        own.wrote("a.txt");

        assertTrue(own.isOwn("a.txt"));
    }

    @Test
    void aFileEditedAfterTheSyncWroteItIsNotOwn() throws Exception {
        OwnWrites own = new OwnWrites(root);
        write("a.txt", "one", 1_000_000);
        own.wrote("a.txt");

        write("a.txt", "three", 1_000_000);

        assertFalse(own.isOwn("a.txt"));
    }

    @Test
    void aFileRewrittenWithTheSameSizeButAnotherTimeIsNotOwn() throws Exception {
        OwnWrites own = new OwnWrites(root);
        write("a.txt", "one", 1_000_000);
        own.wrote("a.txt");

        write("a.txt", "two", 2_000_000);

        assertFalse(own.isOwn("a.txt"));
    }

    @Test
    void aPathTheSyncNeverWroteIsNotOwn() throws Exception {
        OwnWrites own = new OwnWrites(root);
        write("a.txt", "one", 1_000_000);

        assertFalse(own.isOwn("a.txt"));
    }

    @Test
    void aRemovalByTheSyncCountsAsOwnUntilThePathIsCreatedAgain() throws Exception {
        OwnWrites own = new OwnWrites(root);
        write("a.txt", "one", 1_000_000);
        Files.delete(root.resolve("a.txt"));
        own.wrote("a.txt");
        assertTrue(own.isOwn("a.txt"));

        write("a.txt", "again", 1_000_000);

        assertFalse(own.isOwn("a.txt"));
    }

    @Test
    void theFoldersAboveAFileTheSyncWroteCountAsOwnToo() throws Exception {
        OwnWrites own = new OwnWrites(root);
        write("sub/deep/a.txt", "one", 1_000_000);
        own.wrote("sub/deep/a.txt");

        assertTrue(own.isOwn("sub/deep"));
        assertTrue(own.isOwn("sub"));
    }

    @Test
    void aFolderTheSyncCreatedIsStillOwnAfterFilesAreAddedToIt() throws Exception {
        OwnWrites own = new OwnWrites(root);
        Files.createDirectories(root.resolve("sub"));
        own.wrote("sub");

        write("sub/new.txt", "x", 1_000_000);

        assertTrue(own.isOwn("sub"));
        assertFalse(own.isOwn("sub/new.txt"));
    }
}
