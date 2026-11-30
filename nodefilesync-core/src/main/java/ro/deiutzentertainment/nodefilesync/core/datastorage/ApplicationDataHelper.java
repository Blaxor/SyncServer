package ro.deiutzentertainment.nodefilesync.core.datastorage;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Message;
import com.google.protobuf.Parser;
import lombok.extern.slf4j.Slf4j;
import ro.deiutzentertainment.nodefilesync.proto.TIndexState;
import ro.deiutzentertainment.nodefilesync.proto.TLastSynced;
import ro.deiutzentertainment.nodefilesync.proto.TPendingState;
import ro.deiutzentertainment.nodefilesync.proto.TTargets;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

/**
 * NFILESYNC-5 (Local state store): reads and writes the device's client state files, per the v1
 * design (section 3): {@code targets.pb}, {@code folders/<id>/last_synced.pb}, {@code pending.pb}
 * and {@code index.pb}, under the per-OS state directory ({@link StateDirectory}).
 *
 * <p>Replaces the previous Gson/JSON {@code LocalDataModel} persistence (kept on disk as a single
 * {@code local_data.dat} file) with protobuf binary files, one per concern, written atomically
 * ({@link AtomicFiles}) and guarded by the state folder's exclusive lock ({@link StateLock}) for
 * the duration of each read-modify-write, per the "One writer" rule.
 *
 * <p>{@link DataFileType} and {@link ro.deiutzentertainment.nodefilesync.core.datastorage.model.LocalDataModel}
 * are intentionally left in place unused: they are out of this task's deletion scope (see
 * {@code LegacyCleanupTest}).
 */
@Slf4j
public class ApplicationDataHelper {

    private static volatile ApplicationDataHelper instance;

    public static ApplicationDataHelper getInstance() {
        if (instance == null) {
            synchronized (ApplicationDataHelper.class) {
                if (instance == null) {
                    instance = new ApplicationDataHelper(new StateDirectory());
                }
            }
        }
        return instance;
    }

    /** Test-only escape hatch so tests can point this at a temp directory instead of the real one. */
    public static void setInstanceForTesting(ApplicationDataHelper helper) {
        instance = helper;
    }

    private final StateDirectory stateDirectory;

    public ApplicationDataHelper(StateDirectory stateDirectory) {
        this.stateDirectory = stateDirectory;
        log.info("Using \"{}\" as the local state directory", stateDirectory.root());
    }

    public StateDirectory getStateDirectory() {
        return stateDirectory;
    }

    // --- targets.pb ------------------------------------------------------------------------

    public TTargets getTargets() {
        return readProto(stateDirectory.file("targets.pb"), TTargets.parser(), TTargets.getDefaultInstance());
    }

    public void updateTargets(TTargets targets) {
        writeProtoLocked(stateDirectory.file("targets.pb"), targets);
    }

    // --- folders/<id>/last_synced.pb ---------------------------------------------------------

    public TLastSynced getLastSynced(String folderId) {
        return readProto(stateDirectory.folderFile(folderId, "last_synced.pb"), TLastSynced.parser(),
                TLastSynced.getDefaultInstance());
    }

    public void updateLastSynced(String folderId, TLastSynced lastSynced) {
        writeProtoLocked(stateDirectory.folderFile(folderId, "last_synced.pb"), lastSynced);
    }

    // --- pending.pb --------------------------------------------------------------------------

    public TPendingState getPending() {
        return readProto(stateDirectory.file("pending.pb"), TPendingState.parser(),
                TPendingState.getDefaultInstance());
    }

    public void updatePending(TPendingState pending) {
        writeProtoLocked(stateDirectory.file("pending.pb"), pending);
    }

    // --- index.pb ----------------------------------------------------------------------------

    public TIndexState getIndex() {
        return readProto(stateDirectory.file("index.pb"), TIndexState.parser(),
                TIndexState.getDefaultInstance());
    }

    public void updateIndex(TIndexState index) {
        writeProtoLocked(stateDirectory.file("index.pb"), index);
    }

    // --- shared helpers ------------------------------------------------------------------------

    private <T extends Message> T readProto(Path path, Parser<T> parser, T empty) {
        try {
            byte[] bytes = AtomicFiles.readOrEmpty(path);
            if (bytes.length == 0) {
                return empty;
            }
            return parser.parseFrom(bytes);
        } catch (InvalidProtocolBufferException e) {
            // A partially written or corrupt file would mean a write was not actually atomic;
            // fail loudly instead of silently losing state.
            throw new UncheckedIOException("Corrupt state file " + path, e);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read state file " + path, e);
        }
    }

    private void writeProtoLocked(Path path, Message message) {
        try (StateLock lock = StateLock.acquire(stateDirectory.root())) {
            AtomicFiles.writeAtomic(path, message.toByteArray());
        } catch (LockTimeoutException e) {
            throw new StateLockedException(e.getMessage(), e);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write state file " + path, e);
        }
    }
}
