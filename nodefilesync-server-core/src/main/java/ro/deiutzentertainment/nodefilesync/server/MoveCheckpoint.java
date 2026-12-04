package ro.deiutzentertainment.nodefilesync.server;

/** Called by {@link FolderMover} after each step of a move; tests use it to stop a move part way. */
@FunctionalInterface
public interface MoveCheckpoint {

    String COPIED = "copied";
    String MARKER_WRITTEN = "marker-written";
    String SWITCHED = "switched";
    String OLD_MARKER_REMOVED = "old-marker-removed";

    MoveCheckpoint NONE = step -> {
    };

    void reached(String step);
}
