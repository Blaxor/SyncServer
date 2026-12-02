package ro.deiutzentertainment.nodefilesync.core.datastorage;

import com.google.protobuf.ByteString;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.proto.TIndexEntry;
import ro.deiutzentertainment.nodefilesync.proto.TIndexState;
import ro.deiutzentertainment.nodefilesync.proto.TPendingOperation;
import ro.deiutzentertainment.nodefilesync.proto.TPendingState;
import ro.deiutzentertainment.nodefilesync.proto.TSyncedFile;
import ro.deiutzentertainment.nodefilesync.proto.TTarget;
import ro.deiutzentertainment.nodefilesync.proto.TTargets;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationDataHelperTest {

    @Test
    void stateDirectoryIsCreatedUnderTheGivenRoot(@TempDir Path root) {
        Path stateRoot = root.resolve("state");
        new ApplicationDataHelper(new StateDirectory(stateRoot));
        assertTrue(Files.isDirectory(stateRoot));
    }

    @Test
    void targetsSurviveARestart(@TempDir Path root) {
        ApplicationDataHelper first = new ApplicationDataHelper(new StateDirectory(root));
        first.updateTargets(TTargets.newBuilder()
                .addTargets(TTarget.newBuilder().setFolderId("f1").setLocalPath("/home/user/Games").build())
                .build());

        // "Restart": a brand-new helper instance (new JVM, in practice) reading the same directory.
        ApplicationDataHelper afterRestart = new ApplicationDataHelper(new StateDirectory(root));
        TTargets reloaded = afterRestart.getTargets();

        assertEquals(1, reloaded.getTargetsCount());
        assertEquals("f1", reloaded.getTargets(0).getFolderId());
        assertEquals("/home/user/Games", reloaded.getTargets(0).getLocalPath());
    }

    @Test
    void lastSyncedIsPerFolderAndSurvivesARestart(@TempDir Path root) {
        ApplicationDataHelper first = new ApplicationDataHelper(new StateDirectory(root));
        first.updateLastSynced("folder-a", ro.deiutzentertainment.nodefilesync.proto.TLastSynced.newBuilder()
                .setFolderId("folder-a")
                .addFiles(TSyncedFile.newBuilder().setPath("save.dat").setSize(42).setMtimeMillis(123)
                        .setHash(ByteString.copyFrom(new byte[]{1, 2, 3})).build())
                .build());
        first.updateLastSynced("folder-b", ro.deiutzentertainment.nodefilesync.proto.TLastSynced.newBuilder()
                .setFolderId("folder-b")
                .build());

        ApplicationDataHelper afterRestart = new ApplicationDataHelper(new StateDirectory(root));
        assertEquals(1, afterRestart.getLastSynced("folder-a").getFilesCount());
        assertEquals(0, afterRestart.getLastSynced("folder-b").getFilesCount());
        assertEquals(0, afterRestart.getLastSynced("unknown-folder").getFilesCount(),
                "an unknown folder must read back as empty, not throw");
    }

    @Test
    void pendingAndIndexSurviveARestart(@TempDir Path root) {
        ApplicationDataHelper first = new ApplicationDataHelper(new StateDirectory(root));
        first.updatePending(TPendingState.newBuilder()
                .addOperations(TPendingOperation.newBuilder().setFolderId("f1").setPath("a.txt").setOperation("send").build())
                .build());
        first.updateIndex(TIndexState.newBuilder()
                .addEntries(TIndexEntry.newBuilder().setFolderId("f1").setPath("a.txt").setSize(1).build())
                .build());

        ApplicationDataHelper afterRestart = new ApplicationDataHelper(new StateDirectory(root));
        assertEquals(1, afterRestart.getPending().getOperationsCount());
        assertEquals(1, afterRestart.getIndex().getEntriesCount());
    }

    @Test
    void aCorruptStateFileFailsLoudlyInsteadOfSilentlyLosingState(@TempDir Path root) throws Exception {
        ApplicationDataHelper helper = new ApplicationDataHelper(new StateDirectory(root));
        helper.updateTargets(TTargets.newBuilder()
                .addTargets(TTarget.newBuilder().setFolderId("f1").setLocalPath("/x").build())
                .build());

        // Simulate an interrupted write that (hypothetically) left a truncated/garbage file behind
        // -- this should never happen given writeAtomic's rename, but if it ever does, reads must
        // fail loudly rather than silently returning an empty/partial state.
        Path targetsFile = root.resolve("targets.pb");
        // An 11-byte run of 0xFF is not a valid protobuf encoding under any interpretation: a
        // varint is at most 10 bytes, so parsing this reliably throws rather than silently
        // producing some other message.
        byte[] malformedVarint = new byte[11];
        java.util.Arrays.fill(malformedVarint, (byte) 0xFF);
        Files.write(targetsFile, malformedVarint);

        assertThrows(UncheckedIOException.class, helper::getTargets);
    }
}
