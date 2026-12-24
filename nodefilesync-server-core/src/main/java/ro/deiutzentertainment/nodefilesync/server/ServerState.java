package ro.deiutzentertainment.nodefilesync.server;

import com.google.protobuf.InvalidProtocolBufferException;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateFileException;
import ro.deiutzentertainment.nodefilesync.proto.TFolderDevices;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMoveJournal;
import ro.deiutzentertainment.nodefilesync.proto.TRetiredFolder;
import ro.deiutzentertainment.nodefilesync.proto.TRetiredFolders;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolder;
import ro.deiutzentertainment.nodefilesync.proto.TServerFolders;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The server's state folder: {@code folders.pb}, {@code move-journal.pb} and, per share,
 * {@code folders/<id>/manifest.pb}, {@code index.pb} and {@code devices.pb}. Every write is atomic.
 */
public final class ServerState {

    private final Path root;
    private final Map<String, Long> versions = new HashMap<>();

    public ServerState(Path root) {
        this.root = root.toAbsolutePath().normalize();
    }

    public Path root() {
        return root;
    }

    public synchronized List<TServerFolder> folders() {
        return readFolders().getFoldersList();
    }

    public synchronized Optional<TServerFolder> folder(String folderId) {
        return readFolders().getFoldersList().stream().filter(f -> f.getFolderId().equals(folderId)).findFirst();
    }

    /** Adds the folder, or replaces the one with the same id. */
    public synchronized void putFolder(TServerFolder folder) {
        TServerFolders.Builder b = TServerFolders.newBuilder();
        boolean replaced = false;
        for (TServerFolder f : readFolders().getFoldersList()) {
            if (f.getFolderId().equals(folder.getFolderId())) {
                b.addFolders(folder);
                replaced = true;
            } else {
                b.addFolders(f);
            }
        }
        if (!replaced) {
            b.addFolders(folder);
        }
        write(root.resolve("folders.pb"), b.build().toByteArray());
    }

    /**
     * Ends the share: it leaves the list of shares and its manifest, index and device records are removed,
     * and its id is kept in the list of retired ids. The share's files are not touched.
     */
    public synchronized void retire(String folderId, long nowMillis) {
        TServerFolder folder = folder(folderId).orElseThrow(() -> new IllegalArgumentException("no share " + folderId));
        TServerFolders.Builder remaining = TServerFolders.newBuilder();
        readFolders().getFoldersList().stream().filter(f -> !f.getFolderId().equals(folderId))
                .forEach(remaining::addFolders);
        TRetiredFolders.Builder retired = readRetired().toBuilder().addFolders(TRetiredFolder.newBuilder()
                .setFolderId(folderId).setName(folder.getName()).setRetiredMillis(nowMillis));
        write(root.resolve("retired-folders.pb"), retired.build().toByteArray());
        write(root.resolve("folders.pb"), remaining.build().toByteArray());
        deleteTree(folderDir(folderId));
        versions.remove(folderId);
    }

    /** True when the id belongs to a share that was ended; such an id is never used again. */
    public synchronized boolean isRetired(String folderId) {
        return readRetired().getFoldersList().stream().anyMatch(f -> f.getFolderId().equals(folderId));
    }

    /** The folder's manifest; version 0 with no entries if none was stored yet. */
    public synchronized TMetadata manifest(String folderId) {
        Path file = folderDir(folderId).resolve("manifest.pb");
        byte[] bytes = read(file);
        if (bytes.length == 0) {
            return TMetadata.newBuilder().setId(folderId).setVersion(0)
                    .setChunkerVersion(ChunkerVersion.current().id()).build();
        }
        return parse(file, () -> TMetadata.parseFrom(bytes));
    }

    /** The version of the folder's manifest, kept in memory so a version check does not read the manifest. */
    public synchronized long manifestVersion(String folderId) {
        return versions.computeIfAbsent(folderId, id -> manifest(id).getVersion());
    }

    public synchronized void putManifest(String folderId, TMetadata manifest) {
        write(folderDir(folderId).resolve("manifest.pb"), manifest.toByteArray());
        versions.put(folderId, manifest.getVersion());
    }

    public synchronized TFolderDevices devices(String folderId) {
        Path file = folderDir(folderId).resolve("devices.pb");
        byte[] bytes = read(file);
        return parse(file, () -> TFolderDevices.parseFrom(bytes));
    }

    public synchronized void putDevices(String folderId, TFolderDevices devices) {
        write(folderDir(folderId).resolve("devices.pb"), devices.toByteArray());
    }

    /** True while the server does not look for edits made directly in the share's folder. */
    public synchronized boolean watchPaused(String folderId) {
        return pausedIds().contains(folderId);
    }

    /** Pauses or resumes looking for edits made directly in the share's folder; kept across restarts. */
    public synchronized void setWatchPaused(String folderId, boolean paused) {
        Set<String> ids = pausedIds();
        if (paused ? !ids.add(folderId) : !ids.remove(folderId)) {
            return;
        }
        write(root.resolve("watch-paused.txt"), String.join("\n", ids).getBytes(StandardCharsets.UTF_8));
    }

    private Set<String> pausedIds() {
        Set<String> ids = new TreeSet<>();
        for (String line : new String(read(root.resolve("watch-paused.txt")), StandardCharsets.UTF_8).split("\n")) {
            if (!line.isBlank()) {
                ids.add(line.trim());
            }
        }
        return ids;
    }

    /** Where the folder's index cache lives; see {@link ServerIndex}. */
    public Path indexFile(String folderId) {
        return folderDir(folderId).resolve("index.pb");
    }

    public synchronized Optional<TMoveJournal> moveJournal() {
        Path file = root.resolve("move-journal.pb");
        byte[] bytes = read(file);
        if (bytes.length == 0) {
            return Optional.empty();
        }
        return Optional.of(parse(file, () -> TMoveJournal.parseFrom(bytes)));
    }

    public synchronized void putMoveJournal(TMoveJournal journal) {
        write(root.resolve("move-journal.pb"), journal.toByteArray());
    }

    public synchronized void clearMoveJournal() {
        try {
            Files.deleteIfExists(root.resolve("move-journal.pb"));
        } catch (IOException e) {
            throw StateFileException.notWritable("could not remove the finished move from " + root + ": " + e, e);
        }
    }

    private Path folderDir(String folderId) {
        Path dir = root.resolve("folders").resolve(folderId).normalize();
        if (!dir.getParent().equals(root.resolve("folders"))) {
            throw new IllegalArgumentException("invalid folder id: " + folderId);
        }
        return dir;
    }

    private TRetiredFolders readRetired() {
        Path file = root.resolve("retired-folders.pb");
        byte[] bytes = read(file);
        return parse(file, () -> TRetiredFolders.parseFrom(bytes));
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> all = Files.walk(dir)) {
            for (Path p : all.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            throw StateFileException.notWritable("could not remove " + dir + ": " + e, e);
        }
    }

    private TServerFolders readFolders() {
        Path file = root.resolve("folders.pb");
        byte[] bytes = read(file);
        return parse(file, () -> TServerFolders.parseFrom(bytes));
    }

    private static byte[] read(Path p) {
        try {
            return AtomicFiles.readOrEmpty(p);
        } catch (IOException e) {
            throw StateFileException.unreadable("could not read the state file " + p + ": " + e, e);
        }
    }

    private static void write(Path p, byte[] content) {
        try {
            AtomicFiles.writeAtomic(p, content);
        } catch (IOException e) {
            throw StateFileException.notWritable("could not write the state file " + p + ": " + e, e);
        }
    }

    private interface Parser<T> {
        T parse() throws InvalidProtocolBufferException;
    }

    private static <T> T parse(Path file, Parser<T> parser) {
        try {
            return parser.parse();
        } catch (InvalidProtocolBufferException e) {
            throw StateFileException.unreadable("the state file " + file + " is damaged: " + e.getMessage(), e);
        }
    }
}
