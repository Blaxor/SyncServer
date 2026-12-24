package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.StatusRuntimeException;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.datastorage.AtomicFiles;
import ro.deiutzentertainment.nodefilesync.core.datastorage.LockTimeoutException;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.error.ErrorCode;
import ro.deiutzentertainment.nodefilesync.core.error.Refusal;
import ro.deiutzentertainment.nodefilesync.core.folder.CaseSensitivity;
import ro.deiutzentertainment.nodefilesync.core.folder.ExcludeMatcher;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.core.manifest.UnreadableRootException;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFolderRemoval;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.io.PrintStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * This device leaves a shared folder. When the folder and its marker are present the copy is deleted: only
 * files that are unchanged since the last sync, and excluded files; anything else is kept and the removal
 * stays partial until it is run again. When the folder or marker is missing or wrong, or when files are to
 * be kept, nothing is deleted and the device only stops syncing. The server is told the device left; that
 * sends no deletions.
 */
public final class FolderRemove {

    /** What the person asked for. */
    public record Options(boolean keepFiles, boolean force, boolean yes) {
    }

    /** Asks the person a yes or no question. */
    public interface Confirm {
        boolean ask(String question) throws IOException;
    }

    private record Counts(int files, long bytes, int excluded, long excludedBytes, int unsent) {
    }

    private record Scan(Map<String, TFileMetadata> entries, ExcludeMatcher excludes, Counts counts) {
    }

    private enum Contact { REACHED, UNREACHABLE, NO_SHARE, ENDED }

    private final FolderSync sync;
    private final FolderRegistry registry;
    private final Path stateRoot;
    private final PrintStream out;
    private final PrintStream err;
    private Consumer<String> beforeDelete = path -> { };
    private Duration syncWait = StateLock.DEFAULT_WAIT;

    public FolderRemove(FolderSync sync, FolderRegistry registry, Path stateRoot, PrintStream out, PrintStream err) {
        this.sync = sync;
        this.registry = registry;
        this.stateRoot = stateRoot;
        this.out = out;
        this.err = err;
    }

    /** How long to wait for a sync that is still running before giving up. */
    void syncWait(Duration wait) {
        this.syncWait = wait;
    }

    /** Called with a file's path just before it is re-checked and deleted. */
    void beforeDelete(Consumer<String> hook) {
        this.beforeDelete = hook;
    }

    /** @return 0 when the device left, 1 when it was refused or cancelled */
    public int run(FolderRecord folder, Options options, Confirm confirm) throws IOException {
        String name = folder.name();
        Path root = folder.localPath();
        Optional<TFolderRemoval> resumed = FolderRemovalState.read(stateRoot, folder.id());
        String problem = situation(folder);
        boolean keep = options.keepFiles() || resumed.map(TFolderRemoval::getKeepFiles).orElse(false);
        boolean deleting = problem == null && !keep;
        if (deleting) {
            String unsafe = unsafeReason(folder);
            if (unsafe != null) {
                err.println(ErrorCode.UNSAFE_TO_DELETE.in(
                        "folder remove: " + root + " is " + unsafe + "; nothing was changed"));
                return 1;
            }
        }
        Map<String, TFileMetadata> lastSent = readLastSent(folder.id());
        Scan scan = null;
        if (deleting) {
            scan = scan(folder, lastSent);
            if (scan == null) {
                return 1;
            }
        }

        Contact contact = Contact.REACHED;
        int notHeld = 0;
        if (resumed.isEmpty()) {
            TMetadata server = null;
            try {
                server = sync.manifest(folder.id()).getManifest();
            } catch (FolderSync.ShareEndedException e) {
                contact = Contact.ENDED;
            } catch (FolderSync.SyncException e) {
                contact = Contact.NO_SHARE;
            } catch (StatusRuntimeException e) {
                if (SyncRunner.code(e) != ErrorCode.SERVER_UNREACHABLE) {
                    err.println("folder remove: " + SyncRunner.describe(e, "the server"));
                    return 1;
                }
                contact = Contact.UNREACHABLE;
            }
            if (server != null && deleting) {
                notHeld = notHeld(lastSent, server, scan.excludes());
            }
            if (!options.force()) {
                Refusal refusal = refusal(contact, deleting, scan, notHeld);
                if (refusal != null) {
                    err.println(refusal.code().in("folder remove: " + refusal.reason() + "; nothing was changed"));
                    return 1;
                }
            }
        }
        if (contact == Contact.ENDED) {
            keep = true;
            deleting = false;
            out.println(name + ": the server ended this share; the files here are kept");
        }

        if (deleting && options.force() && resumed.isEmpty()) {
            if (scan.counts().unsent() > 0) {
                out.println("warning: " + scan.counts().unsent()
                        + " local changes were not sent and will never reach the server; those files are kept here");
            }
            if (notHeld > 0) {
                out.println("warning: " + notHeld + " synced files are not held by the server in this version");
            }
        }
        if (contact == Contact.UNREACHABLE || contact == Contact.NO_SHARE) {
            out.println("warning: the server " + (contact == Contact.UNREACHABLE ? "cannot be reached" : "has no such share")
                    + "; the leave is sent on the next contact");
        }
        if (!options.yes() && !confirm.ask(question(folder, problem, deleting, scan))) {
            err.println("folder remove: cancelled; nothing was changed");
            return 1;
        }

        FolderRemovalState.write(stateRoot, folder.id(), TFolderRemoval.newBuilder().setKeepFiles(keep).build());
        registry.update(folder.withEnabled(false));
        Scan finalScan;
        try (StateLock ignored = waitForRunningSync(folder)) {
            finalScan = deleting ? scan(folder, lastSent) : null;
            if (deleting && finalScan == null) {
                return 1;
            }
            if (contact != Contact.ENDED) {
                PendingLeaves.add(stateRoot, folder.id());
            }
            PendingLeaves.flush(stateRoot, sync);
            if (PendingLeaves.ids(stateRoot).contains(folder.id())) {
                out.println("warning: the server was not told yet; it is told on the next contact");
            }
            if (deleting) {
                deleteCopy(folder, lastSent, finalScan);
            }
        } catch (LockTimeoutException e) {
            err.println(ErrorCode.SYNC_ALREADY_RUNNING.in(
                    "folder remove: a sync of '" + name + "' is still running; the folder is paused and marked"
                    + " as being removed. Run 'nodefilesync folder remove " + name + "' again to finish"));
            return 1;
        }

        if (!deleting) {
            FolderLeave.dropLocal(folder, registry, stateRoot);
            out.println(problem != null ? "Left folder '" + name + "' (" + problem + "); nothing was deleted at " + root
                    : "Left folder '" + name + "'; its files are kept at " + root);
            return 0;
        }
        List<String> kept = remaining(root);
        if (kept.isEmpty()) {
            FolderLeave.dropLocal(folder, registry, stateRoot);
            try {
                Files.deleteIfExists(root);
            } catch (DirectoryNotEmptyException e) {
                // something appeared in the folder meanwhile; it stays
            }
            out.println("Removed folder '" + name + "' from this device: deleted " + finalScan.counts().files()
                    + " files (" + SyncRunner.size(finalScan.counts().bytes()) + ") and "
                    + finalScan.counts().excluded() + " excluded files");
            return 0;
        }
        FolderRemovalState.write(stateRoot, folder.id(), TFolderRemoval.newBuilder().setPartial(true)
                .addAllKeptPaths(kept).build());
        out.println("Removed folder '" + name + "' from this device except " + kept.size() + " kept files:");
        kept.forEach(p -> out.println("  " + p));
        out.println("Run 'nodefilesync folder remove " + name + "' again to finish, or delete them yourself first.");
        return 0;
    }

    /** Waits for a sync of the folder that is still running; the agent ends its own as soon as the folder is paused. */
    private StateLock waitForRunningSync(FolderRecord folder) throws IOException, LockTimeoutException {
        return StateLock.acquire(new StateDirectory(stateRoot).folderDir(folder.id()), syncWait);
    }

    /** Why the folder is only left, not deleted: it or its marker is missing or wrong; null when both are fine. */
    private static String situation(FolderRecord folder) throws IOException {
        Path root = folder.localPath();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return "folder missing";
        }
        Optional<String> marker = FolderMarkerFile.read(root);
        if (marker.isEmpty()) {
            return "folder marker missing";
        }
        if (!marker.get().equals(folder.id())) {
            return "folder marker holds another folder id";
        }
        return null;
    }

    /** Why the folder must never be deleted, or null: a drive root, the home folder or a folder holding it, or one holding another share. */
    private String unsafeReason(FolderRecord folder) {
        Path path = folder.localPath().toAbsolutePath().normalize();
        if (path.getParent() == null) {
            return "a drive root";
        }
        Path home = Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
        if (path.equals(home) || home.startsWith(path)) {
            return "the home folder or a folder holding it";
        }
        for (FolderRecord other : registry.findAll()) {
            if (!other.id().equals(folder.id())
                    && other.localPath().toAbsolutePath().normalize().startsWith(path)) {
                return "a folder that holds another shared folder ('" + other.name() + "')";
            }
        }
        return null;
    }

    /** Why the device may not leave without --force, or null when it may. */
    private static Refusal refusal(Contact contact, boolean deleting, Scan scan, int notHeld) {
        return switch (contact) {
            case UNREACHABLE -> new Refusal(ErrorCode.SERVER_UNREACHABLE,
                    "the server cannot be reached; try again later, or use --force to leave anyway"
                            + (deleting ? " (" + scan.counts().unsent() + " unsent changes would be lost)" : ""));
            case NO_SHARE -> new Refusal(ErrorCode.SHARE_NOT_FOUND,
                    "the server has no share with this id; use --force to leave anyway");
            default -> {
                if (deleting && scan.counts().unsent() > 0) {
                    yield new Refusal(ErrorCode.UNSENT_CHANGES, scan.counts().unsent()
                            + " local changes were not sent; run 'nodefilesync sync' first, or use --force");
                }
                if (deleting && notHeld > 0) {
                    yield new Refusal(ErrorCode.FILES_NOT_ON_SERVER, notHeld
                            + " synced files are not on the server in this version; run 'nodefilesync sync' first,"
                            + " or use --force");
                }
                yield null;
            }
        };
    }

    private String question(FolderRecord folder, String problem, boolean deleting, Scan scan) {
        if (!deleting) {
            return "Stop syncing '" + folder.name() + "' on this device and keep the files at " + folder.localPath()
                    + (problem != null ? " (" + problem + ")" : "") + "?";
        }
        Counts c = scan.counts();
        return "Delete this device's copy of '" + folder.name() + "' at " + folder.localPath() + ": " + c.files()
                + " files (" + SyncRunner.size(c.bytes()) + ")"
                + (c.excluded() > 0 ? ", and " + c.excluded() + " excluded files (" + SyncRunner.size(c.excludedBytes())
                + ") that exist nowhere else" : "") + "?";
    }

    /** Scans the folder for the counts; null, after printing why, when the folder cannot be read. */
    private Scan scan(FolderRecord folder, Map<String, TFileMetadata> lastSent) throws IOException {
        ManifestBuilder builder = new ManifestBuilder(folder.localPath(), ChunkerVersion.current(), lastSent.keySet());
        TMetadata scanned;
        try {
            scanned = builder.build();
        } catch (UnreadableRootException e) {
            err.println(e.code().in("folder remove: " + e.getMessage()));
            return null;
        }
        ExcludeMatcher excludes = ExcludeMatcher.compile(folder.excludes(), CaseSensitivity.forCurrentOs());
        Map<String, TFileMetadata> entries = new HashMap<>();
        int files = 0;
        long bytes = 0;
        int excluded = 0;
        long excludedBytes = 0;
        int unsent = 0;
        for (TFileMetadata f : scanned.getFilesList()) {
            String path = FolderSync.relativePath(f);
            if (isOwn(path)) {
                continue;
            }
            entries.put(path, f);
            boolean isFile = f.getEntryType() == EEntryType.E_ENTRY_TYPE_FILE;
            boolean isDir = f.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY;
            if (excludes.isExcluded(path, isDir, f.getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK)) {
                if (isFile) {
                    excluded++;
                    excludedBytes += f.getSize();
                }
                continue;
            }
            if (isFile) {
                files++;
                bytes += f.getSize();
            }
            TFileMetadata b = lastSent.get(path);
            if (!isDir && (b == null || !FolderSync.sameContent(f, b))) {
                unsent++;
            }
        }
        return new Scan(entries, excludes, new Counts(files, bytes, excluded, excludedBytes, unsent));
    }

    /** The synced files and links the server does not hold in the version this device last synced. */
    private static int notHeld(Map<String, TFileMetadata> lastSent, TMetadata server, ExcludeMatcher excludes) {
        Map<String, TFileMetadata> held = new HashMap<>();
        for (TFileMetadata f : server.getFilesList()) {
            if (!f.getDeleted()) {
                held.put(FolderSync.relativePath(f), f);
            }
        }
        int missing = 0;
        for (Map.Entry<String, TFileMetadata> e : lastSent.entrySet()) {
            TFileMetadata b = e.getValue();
            if (b.getEntryType() == EEntryType.E_ENTRY_TYPE_DIRECTORY
                    || excludes.isExcluded(e.getKey(), false, b.getEntryType() == EEntryType.E_ENTRY_TYPE_SYMLINK)) {
                continue;
            }
            TFileMetadata s = held.get(e.getKey());
            if (s == null || !FolderSync.sameContent(s, b)) {
                missing++;
            }
        }
        return missing;
    }

    /** Deletes, children first, what is excluded or unchanged since the last sync; keeps everything else. */
    private void deleteCopy(FolderRecord folder, Map<String, TFileMetadata> lastSent, Scan scan) throws IOException {
        Path root = folder.localPath().toAbsolutePath().normalize();
        List<Path> all;
        try (Stream<Path> walk = Files.walk(root)) {
            all = walk.sorted(Comparator.reverseOrder()).toList();
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        for (Path p : all) {
            if (p.equals(root)) {
                continue;
            }
            String relative = root.relativize(p).toString().replace('\\', '/');
            if (FolderMarkerFile.isMarkerPath(relative)) {
                continue;
            }
            try {
                if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
                    Files.delete(p);
                } else if (isOwn(relative) || excluded(scan, relative, p)) {
                    Files.delete(p);
                } else if (unchangedSyncedEntry(p, relative, lastSent, scan)) {
                    Files.delete(p);
                }
            } catch (DirectoryNotEmptyException e) {
                // holds kept files, which are listed
            } catch (IOException e) {
                // stays, and is listed with the kept files
            }
        }
    }

    private static boolean excluded(Scan scan, String relative, Path p) {
        return scan.excludes().isExcluded(relative, false, Files.isSymbolicLink(p));
    }

    /** True when the path is a synced entry that is still exactly the version last synced; re-checked at the moment of deleting. */
    private boolean unchangedSyncedEntry(Path p, String relative, Map<String, TFileMetadata> lastSent, Scan scan)
            throws IOException {
        TFileMetadata scanned = scan.entries().get(relative);
        TFileMetadata synced = lastSent.get(relative);
        if (scanned == null || synced == null || !FolderSync.sameContent(scanned, synced)) {
            return false;
        }
        beforeDelete.accept(relative);
        return FolderSync.isUnchanged(p, scanned, scanned);
    }

    /** Files and links still under the folder, other than its marker, as paths from the folder root. */
    private static List<String> remaining(Path root) throws IOException {
        List<String> kept = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path p : walk.toList()) {
                String relative = root.relativize(p).toString().replace('\\', '/');
                if (!relative.isEmpty() && !FolderMarkerFile.isMarkerPath(relative)
                        && !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
                    kept.add(relative);
                }
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        kept.sort(Comparator.naturalOrder());
        return kept;
    }

    private static boolean isOwn(String path) {
        return FolderMarkerFile.isMarkerPath(path) || path.equals(FolderSync.IN_FOLDER_TEMP)
                || path.startsWith(FolderSync.IN_FOLDER_TEMP + "/");
    }

    private Map<String, TFileMetadata> readLastSent(String folderId) throws IOException {
        Path file = stateRoot.resolve("folders").resolve(folderId).resolve(FolderSync.LAST_SENT_FILE);
        byte[] bytes = AtomicFiles.readOrEmpty(file);
        Map<String, TFileMetadata> map = new HashMap<>();
        if (bytes.length > 0) {
            for (TFileMetadata f : TMetadata.parseFrom(bytes).getFilesList()) {
                map.put(FolderSync.relativePath(f), f);
            }
        }
        return map;
    }
}
