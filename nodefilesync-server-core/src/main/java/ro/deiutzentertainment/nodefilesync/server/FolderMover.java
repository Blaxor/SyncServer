package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.proto.EMovePhase;
import ro.deiutzentertainment.nodefilesync.proto.TMoveJournal;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.List;
import java.util.function.ToLongFunction;

/**
 * Moves a share to another folder on the server. Each step is journaled: a crash before the
 * state switches to the new folder rolls the move back, a crash after it finishes removing
 * the old copy. Pushes get retry-later while the move runs.
 */
public final class FolderMover {

    private static final int MAX_VERIFY_PASSES = 3;

    private final ServerState state;
    private final Coordinator coordinator;
    private final ServerFolderPathRules rules;
    private final ToLongFunction<Path> usableSpace;
    private final MoveCheckpoint checkpoint;

    public FolderMover(ServerState state, Coordinator coordinator, ServerFolderPathRules rules) {
        this(state, coordinator, rules, FolderMover::usableSpaceOf, MoveCheckpoint.NONE);
    }

    /**
     * @param usableSpace free bytes on the volume holding a path
     * @param checkpoint  called after each step of a move
     */
    public FolderMover(ServerState state, Coordinator coordinator, ServerFolderPathRules rules,
                       ToLongFunction<Path> usableSpace, MoveCheckpoint checkpoint) {
        this.state = state;
        this.coordinator = coordinator;
        this.rules = rules;
        this.usableSpace = usableSpace;
        this.checkpoint = checkpoint;
    }

    /** Moves the share's files to {@code destination}, an existing empty folder. */
    public void move(String folderId, Path destination) throws FolderMoveException {
        TServerFolder folder = state.folder(folderId)
                .orElseThrow(() -> new FolderMoveException(ErrorCode.SHARE_NOT_FOUND, "no share with id " + folderId));
        Path from = ServerFolderPathRules.clean(Path.of(folder.getPath()));
        Path to = ServerFolderPathRules.clean(destination);
        if (to.startsWith(from) || from.startsWith(to)) {
            throw new FolderMoveException(ErrorCode.MOVE_OVERLAPS_ITSELF,
                    to + " overlaps the share's current folder " + from);
        }
        List<Path> others = state.folders().stream()
                .filter(f -> !f.getFolderId().equals(folderId))
                .map(f -> Path.of(f.getPath()))
                .toList();
        Refusal refusal = rules.validate(to, others);
        if (refusal != null) {
            throw new FolderMoveException(refusal.code(), refusal.reason());
        }
        if (!ServerFolderPathRules.isEmptyIgnoringLostFound(to)) {
            throw new FolderMoveException(ErrorCode.MOVE_TARGET_NOT_EMPTY, to + " is not empty");
        }
        long needed = sizeOf(from);
        long free = usableSpace.applyAsLong(to);
        if (free < needed) {
            throw new FolderMoveException(ErrorCode.MOVE_NOT_ENOUGH_SPACE, "not enough space at " + to + ": needs "
                    + needed
                    + " bytes, " + free + " free");
        }
        if (state.moveJournal().isPresent()) {
            throw new FolderMoveException(ErrorCode.MOVE_NOT_FINISHED, "another move has not finished yet");
        }
        if (!coordinator.beginMove(folderId)) {
            throw new FolderMoveException(ErrorCode.SHARE_BEING_MOVED, "this share is already being moved");
        }
        try {
            TMoveJournal journal = TMoveJournal.newBuilder().setFolderId(folderId)
                    .setFromPath(from.toString()).setToPath(to.toString())
                    .setPhase(EMovePhase.E_MOVE_PHASE_COPYING).build();
            state.putMoveJournal(journal);
            try {
                copyTree(from, to);
                checkpoint.reached(MoveCheckpoint.COPIED);
                verify(from, to);
                FolderMarkerFile.write(to, folderId);
                checkpoint.reached(MoveCheckpoint.MARKER_WRITTEN);
            } catch (IOException | UncheckedIOException | FolderMoveException e) {
                try {
                    rollBack(journal);
                } catch (IOException left) {
                    throw new FolderMoveException(ErrorCode.MOVE_FAILED, "move failed: " + e
                            + "; removing the unfinished copy failed too, it is retried on restart: " + left, e);
                }
                throw e instanceof FolderMoveException fme ? fme
                        : new FolderMoveException(ErrorCode.MOVE_FAILED, "move failed: " + e, e);
            }
            state.putFolder(folder.toBuilder().setPath(to.toString()).build());
            state.putMoveJournal(journal.toBuilder().setPhase(EMovePhase.E_MOVE_PHASE_SWITCHED).build());
            checkpoint.reached(MoveCheckpoint.SWITCHED);
            finishRemoval(journal);
        } catch (IOException e) {
            throw new FolderMoveException(ErrorCode.MOVE_OLD_COPY_LEFT,
                    "removing the old copy failed; it is retried on restart: " + e, e);
        } finally {
            coordinator.endMove(folderId);
        }
    }

    /** Finishes or rolls back a move a crash interrupted. Call once at start-up. */
    public void recover() throws IOException {
        TMoveJournal journal = state.moveJournal().orElse(null);
        if (journal == null) {
            return;
        }
        TServerFolder folder = state.folder(journal.getFolderId()).orElse(null);
        if (folder == null) {
            state.clearMoveJournal();
            return;
        }
        boolean switched = journal.getPhase() == EMovePhase.E_MOVE_PHASE_SWITCHED
                || ServerFolderPathRules.clean(Path.of(folder.getPath())).toString().equals(journal.getToPath());
        if (switched) {
            state.putFolder(folder.toBuilder().setPath(journal.getToPath()).build());
            Path to = Path.of(journal.getToPath());
            if (FolderMarkerFile.read(to).isEmpty()) {
                FolderMarkerFile.write(to, journal.getFolderId());
            }
            finishRemoval(journal);
        } else {
            rollBack(journal);
        }
    }

    private void finishRemoval(TMoveJournal journal) throws IOException {
        Path from = Path.of(journal.getFromPath());
        Files.deleteIfExists(from.resolve(FolderMarkerFile.FILE_NAME));
        checkpoint.reached(MoveCheckpoint.OLD_MARKER_REMOVED);
        deleteTree(from, rules.isMountRoot(from));
        state.clearMoveJournal();
    }

    private void rollBack(TMoveJournal journal) throws IOException {
        deleteTree(Path.of(journal.getToPath()), true);
        state.clearMoveJournal();
    }

    private static void copyTree(Path from, Path to) throws IOException {
        Files.walkFileTree(from, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (isSkippedAtRoot(from, dir)) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                Files.createDirectories(to.resolve(from.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (!isSkippedAtRoot(from, file)) {
                    copyEntry(file, to.resolve(from.relativize(file).toString()));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                Path target = to.resolve(from.relativize(dir).toString());
                Files.setLastModifiedTime(target, Files.getLastModifiedTime(dir));
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** Re-copies anything that differs from the source until a full pass finds no difference. */
    private static void verify(Path from, Path to) throws IOException, FolderMoveException {
        for (int pass = 0; pass < MAX_VERIFY_PASSES; pass++) {
            boolean[] differed = {false};
            Files.walkFileTree(from, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                    if (isSkippedAtRoot(from, dir)) {
                        return FileVisitResult.SKIP_SUBTREE;
                    }
                    Path target = to.resolve(from.relativize(dir).toString());
                    if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
                        Files.createDirectories(target);
                        differed[0] = true;
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    if (isSkippedAtRoot(from, file)) {
                        return FileVisitResult.CONTINUE;
                    }
                    Path target = to.resolve(from.relativize(file).toString());
                    if (!sameEntry(file, target)) {
                        copyEntry(file, target);
                        differed[0] = true;
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
            if (!differed[0]) {
                return;
            }
        }
        throw new FolderMoveException(ErrorCode.MOVE_KEPT_CHANGING, "files kept changing while the share was copied");
    }

    private static boolean isSkippedAtRoot(Path root, Path p) {
        if (!root.equals(p.getParent())) {
            return false;
        }
        String name = p.getFileName().toString();
        return name.equals(FolderMarkerFile.FILE_NAME) || name.equals(ServerFolderPathRules.LOST_AND_FOUND);
    }

    private static void copyEntry(Path src, Path dst) throws IOException {
        if (Files.isSymbolicLink(src)) {
            Files.deleteIfExists(dst);
            Files.createSymbolicLink(dst, Files.readSymbolicLink(src));
            return;
        }
        Files.copy(src, dst, StandardCopyOption.COPY_ATTRIBUTES, StandardCopyOption.REPLACE_EXISTING,
                LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean sameEntry(Path src, Path dst) throws IOException {
        if (Files.isSymbolicLink(src)) {
            return Files.isSymbolicLink(dst) && Files.readSymbolicLink(src).equals(Files.readSymbolicLink(dst));
        }
        if (!Files.isRegularFile(dst, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        return Arrays.equals(sha256(src), sha256(dst))
                && Files.getLastModifiedTime(src).equals(Files.getLastModifiedTime(dst));
    }

    private static byte[] sha256(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                digest.update(buf, 0, n);
            }
            return digest.digest();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Deletes a folder's contents, then the folder itself unless {@code keepRoot}; lost+found is kept. */
    private static void deleteTree(Path root, boolean keepRoot) throws IOException {
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
            for (Path e : entries) {
                if (keepRoot && e.getFileName().toString().equals(ServerFolderPathRules.LOST_AND_FOUND)) {
                    continue;
                }
                deleteRecursively(e);
            }
        }
        if (!keepRoot) {
            Files.delete(root);
        }
    }

    private static void deleteRecursively(Path p) throws IOException {
        if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
            try (DirectoryStream<Path> entries = Files.newDirectoryStream(p)) {
                for (Path e : entries) {
                    deleteRecursively(e);
                }
            }
        }
        Files.delete(p);
    }

    private static long sizeOf(Path root) throws FolderMoveException {
        long[] total = {0};
        try {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (attrs.isRegularFile()) {
                        total[0] += attrs.size();
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new FolderMoveException(ErrorCode.MOVE_FAILED, "cannot read " + root + ": " + e, e);
        }
        return total[0];
    }

    private static long usableSpaceOf(Path p) {
        try {
            return Files.getFileStore(p).getUsableSpace();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
