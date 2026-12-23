package ro.deiutzentertainment.nodefilesync.server;

import ro.deiutzentertainment.nodefilesync.core.apply.FileAssembler;
import ro.deiutzentertainment.nodefilesync.core.apply.IncomingChunk;
import ro.deiutzentertainment.nodefilesync.core.apply.InsufficientDiskSpaceException;
import ro.deiutzentertainment.nodefilesync.core.apply.PreviousFileState;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkIndex;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.manifest.DeletedVersion;
import ro.deiutzentertainment.nodefilesync.core.manifest.UnreadableRootException;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Brings a share's folder on the server in line with its manifest: creates folders, writes
 * files from uploaded chunks or from chunks already in the share's files, and recreates
 * symlinks. Entries the manifest no longer lists are left alone. A full disk pauses the share
 * and keeps the uploaded chunks, so the next push picks up where this one stopped.
 */
public final class ShareWriter {

    /** Uploaded chunks no manifest uses are removed once they are this old. */
    static final Duration ORPHAN_CHUNK_AGE = Duration.ofHours(1);

    /**
     * @param complete        the folder now matches the manifest
     * @param diskFull        writing stopped because the disk is full; the share is paused
     * @param missingChunkIds chunks the server holds nowhere, so their files were not written
     */
    public record Result(boolean complete, boolean diskFull, List<String> missingChunkIds) {
    }

    private final ServerState state;
    private final ServerIndex index;
    private final ChunkStore store;
    private final Coordinator coordinator;
    private final ServerFolderPathRules rules;
    private final AlertLog alerts;
    private final FreeSpace freeSpace;
    private final FileAssembler assembler = new FileAssembler();
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final Set<String> paused = ConcurrentHashMap.newKeySet();
    /** Shares that are stopped because their folder or marker is gone, so the alert is raised once per stop. */
    private final Set<String> stopped = ConcurrentHashMap.newKeySet();
    /** For each share, the entries this writer wrote or removed, by path; absent means it removed the path. */
    private final Map<String, Map<String, Optional<TFileMetadata>>> ownWrites = new ConcurrentHashMap<>();

    public ShareWriter(ServerState state, ServerIndex index, ChunkStore store, Coordinator coordinator,
                       ServerFolderPathRules rules, AlertLog alerts, FreeSpace freeSpace) {
        this.state = state;
        this.index = index;
        this.store = store;
        this.coordinator = coordinator;
        this.rules = rules;
        this.alerts = alerts;
        this.freeSpace = freeSpace;
    }

    /** True while the share is waiting for disk space. */
    public boolean isPaused(String folderId) {
        return paused.contains(folderId);
    }

    /** Whether the share's files already hold a chunk, according to the index. */
    public boolean filesHoldChunk(String folderId, String chunkId) {
        return chunkIds(indexOrEmpty(folderId)).contains(chunkId);
    }

    /**
     * One chunk's bytes from the uploaded chunks or from the share's files, checked against its id;
     * empty if the server holds it nowhere (or its file was changed since it was written).
     */
    public Optional<byte[]> readChunk(String folderId, String chunkId) {
        Optional<TServerFolder> folder = state.folder(folderId);
        if (folder.isEmpty()) {
            return Optional.empty();
        }
        Path root = Path.of(folder.get().getPath()).toAbsolutePath().normalize();
        return find(folderId, root, chunkIndexOf(indexOrEmpty(folderId)), chunkId);
    }

    /**
     * True when the path in the share's folder still looks as this writer left it: the same kind of entry
     * and, for a file, the same size and modified time; or still absent after the writer removed it.
     */
    public boolean isOwnWrite(String folderId, String relativePath) {
        Optional<TFileMetadata> wrote = ownWrites.getOrDefault(folderId, Map.of()).get(relativePath);
        Optional<TServerFolder> folder = state.folder(folderId);
        if (wrote == null || folder.isEmpty()) {
            return false;
        }
        Path target = insideShare(Path.of(folder.get().getPath()).toAbsolutePath().normalize(), relativePath);
        if (target == null) {
            return false;
        }
        if (wrote.isEmpty()) {
            return !Files.exists(target, LinkOption.NOFOLLOW_LINKS);
        }
        TFileMetadata e = wrote.get();
        try {
            return switch (e.getEntryType()) {
                case E_ENTRY_TYPE_DIRECTORY -> Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS);
                case E_ENTRY_TYPE_SYMLINK -> Files.isSymbolicLink(target);
                default -> Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)
                        && Files.size(target) == e.getSize()
                        && Files.getLastModifiedTime(target).toMillis() == e.getModifiedTimeMillis();
            };
        } catch (IOException ex) {
            return false;
        }
    }

    /** Forgets what this writer wrote into the share; the caller has just looked at the whole folder. */
    void forgetOwnWrites(String folderId) {
        ownWrites.remove(folderId);
    }

    /** Runs the action while no write to the share's folder runs, and keeps writes from starting meanwhile. */
    <T> T exclusive(String folderId, Supplier<T> action) {
        synchronized (locks.computeIfAbsent(folderId, k -> new Object())) {
            return action.get();
        }
    }

    /** Writes whatever the share's folder is missing compared with its manifest. */
    public Result materialize(String folderId) {
        Optional<TServerFolder> folder = state.folder(folderId);
        if (folder.isEmpty() || coordinator.isMoving(folderId)) {
            return new Result(false, false, List.of());
        }
        synchronized (locks.computeIfAbsent(folderId, k -> new Object())) {
            return write(folderId, folder.get());
        }
    }

    private Result write(String folderId, TServerFolder folder) {
        Path root = Path.of(folder.getPath()).toAbsolutePath().normalize();
        if (!rootIntact(folderId, root)) {
            if (stopped.add(folderId)) {
                alerts.add("Share '" + folder.getName() + "' is stopped: its folder or folder marker is missing"
                        + " or does not belong to this share at " + root + ". Nothing was written.");
            }
            return new Result(false, false, List.of());
        }
        stopped.remove(folderId);
        TMetadata manifest = state.manifest(folderId);
        TMetadata current = index.loadOrRebuild(folderId);
        ChunkIndex serverChunks = chunkIndexOf(current);
        Map<String, Optional<TFileMetadata>> mine = ownWrites.computeIfAbsent(folderId, k -> new ConcurrentHashMap<>());
        Map<String, TFileMetadata> written = new TreeMap<>(Coordinator.BYTE_ORDER);
        current.getFilesList().forEach(f -> written.put(Coordinator.relativePath(f), f));

        List<TFileMetadata> entries = new ArrayList<>(manifest.getFilesList());
        entries.sort(Comparator.comparing(Coordinator::relativePath, Coordinator.BYTE_ORDER));
        Set<String> missing = new LinkedHashSet<>();
        Path assembleDir = rules.temporaryDirectory().resolve("assemble").resolve(folderId);
        boolean diskFull = false;
        boolean failed = false;

        // Deleted entries are removed after the new ones are written, so a renamed file is copied from
        // the old one. A second round writes what had to wait for the removal of what stood in its way.
        for (int round = 0; round < 2; round++) {
            failed = false;
            missing.clear();
            for (TFileMetadata e : entries) {
                String path = Coordinator.relativePath(e);
                if (e.getDeleted() || FolderMarkerFile.isMarkerPath(path) || upToDate(e, written.get(path))) {
                    continue;
                }
                Path target = insideShare(root, path);
                if (target == null) {
                    continue;
                }
                try {
                    removeOtherKind(target, written.get(path), e.getEntryType());
                    boolean done = switch (e.getEntryType()) {
                        case E_ENTRY_TYPE_DIRECTORY -> writeDirectory(target);
                        case E_ENTRY_TYPE_SYMLINK -> writeSymlink(root, target, e.getSymlinkTarget());
                        case E_ENTRY_TYPE_FILE -> writeFile(folderId, root, target, path, e, written.get(path),
                                serverChunks, assembleDir, missing);
                        default -> true;
                    };
                    if (done) {
                        written.put(path, e);
                        mine.put(path, Optional.of(e));
                    } else {
                        failed = true;
                    }
                } catch (InsufficientDiskSpaceException ex) {
                    diskFull = true;
                    break;
                } catch (IOException | RuntimeException ex) {
                    failed = true;
                }
            }
            removeDeleted(root, entries, written, mine);
            if (!failed || diskFull) {
                break;
            }
        }

        index.save(folderId, TMetadata.newBuilder().setId(folderId).setVersion(manifest.getVersion())
                .setChunkerVersion(manifest.getChunkerVersion()).addAllFiles(written.values()).build());

        if (diskFull) {
            if (paused.add(folderId)) {
                alerts.add("Share '" + folder.getName() + "' is paused: the server disk is full. Uploaded chunks"
                        + " are kept and writing resumes on the next push once there is space.");
            }
            return new Result(false, true, List.copyOf(missing));
        }
        boolean complete = !failed && missing.isEmpty();
        if (complete) {
            paused.remove(folderId);
            chunkIds(manifest).forEach(id -> store.remove(folderId, id));
            store.prune(folderId, Set.of(), ORPHAN_CHUNK_AGE);
        }
        return new Result(complete, false, List.copyOf(missing));
    }

    /** The index, or an empty one when the share's folder is gone and there is no cache to read. */
    private TMetadata indexOrEmpty(String folderId) {
        try {
            return index.loadOrRebuild(folderId);
        } catch (UnreadableRootException e) {
            return TMetadata.getDefaultInstance();
        }
    }

    /** True when the share exists but its folder or folder marker is missing or does not belong to it. */
    public boolean isStopped(String folderId) {
        return state.folder(folderId)
                .map(f -> !rootIntact(folderId, Path.of(f.getPath()).toAbsolutePath().normalize()))
                .orElse(false);
    }

    /** Whether the share's folder exists and its marker file holds the share's id. */
    private static boolean rootIntact(String folderId, Path root) {
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        try {
            return FolderMarkerFile.read(root).filter(folderId::equals).isPresent();
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Removes what the deletion notes name, deepest first. An entry is removed only if the share holds
     * the version the note records; a folder only when it is empty.
     */
    private static void removeDeleted(Path root, List<TFileMetadata> entries, Map<String, TFileMetadata> written,
                                      Map<String, Optional<TFileMetadata>> mine) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            TFileMetadata note = entries.get(i);
            String path = Coordinator.relativePath(note);
            TFileMetadata have = written.get(path);
            if (!note.getDeleted() || have == null || !DeletedVersion.matches(have, note)) {
                continue;
            }
            Path target = insideShare(root, path);
            if (target == null) {
                continue;
            }
            try {
                Files.deleteIfExists(target);
                written.remove(path);
                mine.put(path, Optional.empty());
            } catch (IOException e) {
                // A folder that is not empty, or a file that cannot be removed now, stays; the next write tries again.
            }
        }
    }

    /** Removes the entry the share holds at the path when it is of another kind than the one to be written. */
    private static void removeOtherKind(Path target, TFileMetadata have, EEntryType wanted) throws IOException {
        if (have != null && have.getEntryType() != wanted && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            Files.delete(target);
        }
    }

    private static boolean upToDate(TFileMetadata wanted, TFileMetadata have) {
        if (have == null || have.getEntryType() != wanted.getEntryType()) {
            return false;
        }
        return switch (wanted.getEntryType()) {
            case E_ENTRY_TYPE_FILE -> have.getCheckSum().equals(wanted.getCheckSum())
                    && have.getSize() == wanted.getSize()
                    && have.getModifiedTimeMillis() == wanted.getModifiedTimeMillis()
                    && have.getExecutable() == wanted.getExecutable();
            case E_ENTRY_TYPE_SYMLINK -> have.getSymlinkTarget().equals(wanted.getSymlinkTarget());
            default -> true;
        };
    }

    private static boolean writeDirectory(Path target) throws IOException {
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        Files.createDirectories(target);
        return true;
    }

    private static boolean writeSymlink(Path root, Path target, String linkTarget) throws IOException {
        Path link = Path.of(linkTarget);
        if (link.isAbsolute() || !target.getParent().resolve(link).normalize().startsWith(root)) {
            return false;
        }
        if (Files.isSymbolicLink(target)) {
            Files.delete(target);
        } else if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        Files.createDirectories(target.getParent());
        Files.createSymbolicLink(target, link);
        return true;
    }

    private boolean writeFile(String folderId, Path root, Path target, String path, TFileMetadata e,
                              TFileMetadata have, ChunkIndex serverChunks, Path assembleDir,
                              Set<String> missing) throws IOException {
        boolean sameContent = have != null && have.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE
                && have.getCheckSum().equals(e.getCheckSum()) && have.getSize() == e.getSize()
                && Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS);
        if (!sameContent) {
            // The chunks are staged as copies and the file is assembled beside them before the rename.
            if (freeSpace.usableBytes(root) < 2 * e.getSize()) {
                throw new InsufficientDiskSpaceException(new IOException("No space left on device"));
            }
            // Each chunk is only checked here; its bytes are read again, one chunk at a time,
            // while the file is assembled, so a large file is never held in memory.
            List<IncomingChunk> chunks = new ArrayList<>();
            boolean complete = true;
            for (TFileChunkMetadata c : e.getChunksList()) {
                String id = c.getId();
                if (find(folderId, root, serverChunks, id).isEmpty()) {
                    missing.add(id);
                    complete = false;
                } else if (complete) {
                    chunks.add(new IncomingChunk(id, () -> new ByteArrayInputStream(find(folderId, root, serverChunks, id)
                            .orElseThrow(() -> new IOException("Chunk " + id + " is no longer available")))));
                }
            }
            if (!complete || !chunkListMatches(e)) {
                return false;
            }
            try {
                // The chunk list matches the manifest and each chunk is checked against its id,
                // so the assembled file is the scanned one without a separate content hash.
                assembler.apply(root, assembleDir, path, chunks, diskState(target));
            } finally {
                deleteTree(assembleDir);
            }
        }
        Files.setLastModifiedTime(target, FileTime.fromMillis(e.getModifiedTimeMillis()));
        setExecutable(target, e.getExecutable());
        return true;
    }

    /**
     * A file's checksum in the manifest is the SHA-256 of its chunks' hashes in order. True if
     * the entry's chunk list hashes to it, so the list is the one the device scanned.
     */
    static boolean chunkListMatches(TFileMetadata e) {
        MessageDigest d = sha256();
        for (TFileChunkMetadata c : e.getChunksList()) {
            d.update(HexFormat.of().parseHex(c.getId()));
        }
        return MessageDigest.isEqual(d.digest(), e.getCheckSum().toByteArray());
    }

    /** One chunk's bytes from the uploaded chunks or from the share's files, checked against its id. */
    private Optional<byte[]> find(String folderId, Path root, ChunkIndex serverChunks, String chunkId) {
        return store.get(folderId, chunkId).or(() -> readFromShare(root, serverChunks, chunkId));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static PreviousFileState diskState(Path target) throws IOException {
        if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return PreviousFileState.none();
        }
        return new PreviousFileState(true, Files.size(target), Files.getLastModifiedTime(target).toMillis());
    }

    private static Optional<byte[]> readFromShare(Path root, ChunkIndex serverChunks, String chunkId) {
        if (serverChunks == null) {
            return Optional.empty();
        }
        for (ChunkIndex.Location loc : serverChunks.locate(chunkId)) {
            Path file = insideShare(root, loc.folderPath());
            if (file == null || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
                if (in.length() < loc.offset() + loc.length()) {
                    continue;
                }
                byte[] bytes = new byte[(int) loc.length()];
                in.seek(loc.offset());
                in.readFully(bytes);
                if (ChunkStore.sha256Hex(bytes).equals(chunkId)) {
                    return Optional.of(bytes);
                }
            } catch (IOException ignored) {
                // try the next place this chunk is said to be
            }
        }
        return Optional.empty();
    }

    private static void setExecutable(Path target, boolean executable) throws IOException {
        PosixFileAttributeView view = Files.getFileAttributeView(target, PosixFileAttributeView.class);
        if (view == null) {
            return;
        }
        Set<PosixFilePermission> perms = new HashSet<>(view.readAttributes().permissions());
        boolean changed = executable ? perms.add(PosixFilePermission.OWNER_EXECUTE)
                : perms.remove(PosixFilePermission.OWNER_EXECUTE);
        if (changed) {
            view.setPermissions(perms);
        }
    }

    /** The path inside the share, or null if it would land outside it or on the share root. */
    private static Path insideShare(Path root, String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            return null;
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            return null;
        }
        try {
            Path realRoot = root.toRealPath();
            for (Path p = resolved.getParent(); p != null && !p.equals(root); p = p.getParent()) {
                if (Files.exists(p, LinkOption.NOFOLLOW_LINKS) && !p.toRealPath().startsWith(realRoot)) {
                    return null;
                }
            }
        } catch (IOException e) {
            return null;
        }
        return resolved;
    }

    private static ChunkIndex chunkIndexOf(TMetadata m) {
        try {
            return ChunkIndex.build(m, ChunkerVersion.current());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Set<String> chunkIds(TMetadata m) {
        Set<String> ids = new HashSet<>();
        for (TFileMetadata f : m.getFilesList()) {
            if (f.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE) {
                f.getChunksList().forEach(c -> ids.add(c.getId()));
            }
        }
        return ids;
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
