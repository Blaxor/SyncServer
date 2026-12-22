package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.StatusRuntimeException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.proto.TPendingLeaves;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The folders this device left that the server has not been told about yet. */
public final class PendingLeaves {

    private static final String FILE = "pending-leaves.pb";

    private PendingLeaves() {
    }

    /** The folder ids still to be reported to the server. */
    public static List<String> ids(Path stateRoot) throws IOException {
        byte[] bytes = AtomicFiles.readOrEmpty(stateRoot.resolve(FILE));
        return bytes.length == 0 ? List.of() : List.copyOf(TPendingLeaves.parseFrom(bytes).getFolderIdsList());
    }

    static void add(Path stateRoot, String folderId) throws IOException {
        List<String> ids = new ArrayList<>(ids(stateRoot));
        if (!ids.contains(folderId)) {
            ids.add(folderId);
            write(stateRoot, ids);
        }
    }

    /** Tells the server about each pending leave, in order; stops at the first one it cannot deliver. */
    public static void flush(Path stateRoot, FolderSync sync) throws IOException {
        List<String> ids = new ArrayList<>(ids(stateRoot));
        boolean sent = false;
        while (!ids.isEmpty()) {
            try {
                sync.leave(ids.get(0));
            } catch (StatusRuntimeException e) {
                break;
            }
            ids.remove(0);
            sent = true;
        }
        if (sent) {
            write(stateRoot, ids);
        }
    }

    private static void write(Path stateRoot, List<String> ids) throws IOException {
        if (ids.isEmpty()) {
            Files.deleteIfExists(stateRoot.resolve(FILE));
            return;
        }
        AtomicFiles.writeAtomic(stateRoot.resolve(FILE), TPendingLeaves.newBuilder().addAllFolderIds(ids).build()
                .toByteArray());
    }
}
