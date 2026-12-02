package ro.deiutzentertainment.nodefilesync.core.manifest;

import com.google.protobuf.ByteString;
import ro.deiutzentertainment.nodefilesync.core.chunk.Chunk;
import ro.deiutzentertainment.nodefilesync.core.chunk.ChunkerVersion;
import ro.deiutzentertainment.nodefilesync.core.chunk.FastCdcChunker;
import ro.deiutzentertainment.nodefilesync.core.name.WindowsNameValidator;
import ro.deiutzentertainment.nodefilesync.proto.EEntryType;
import ro.deiutzentertainment.nodefilesync.proto.TFileChunkMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TFileMetadata;
import ro.deiutzentertainment.nodefilesync.proto.TMetadata;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Walks a folder root and builds a {@code TMetadata} manifest: FastCDC chunks every regular
 * file, records every subfolder (empty ones included) and every in-folder symlink, applies
 * the Windows-name rule to every path component, and skips links that point outside the
 * folder. See the design doc §2 ("Windows names") and §3 ("Storage").
 *
 * <p>Not thread-safe; use one instance per scan.
 */
public final class ManifestBuilder {

    private final Path root;
    private final ChunkerVersion chunkerVersion;
    private final FastCdcChunker chunker;
    private final Set<String> alreadySyncedRelativePaths;
    private final List<RefusedEntry> refused = new ArrayList<>();
    private final List<String> retriedAndGaveUp = new ArrayList<>();
    private final List<String> skippedLinks = new ArrayList<>();
    private static final int CHANGING_FILE_MAX_ATTEMPTS = 3;

    public ManifestBuilder(Path root) {
        this(root, ChunkerVersion.current(), Set.of());
    }

    /**
     * @param alreadySyncedRelativePaths relative paths (folder-separator {@code /}) of
     *                                    entries this device already has synced, used to
     *                                    break case-only clashes in favour of the name
     *                                    already synced (design doc §2)
     */
    public ManifestBuilder(Path root, ChunkerVersion chunkerVersion, Set<String> alreadySyncedRelativePaths) {
        this.root = root;
        this.chunkerVersion = chunkerVersion;
        this.chunker = new FastCdcChunker(chunkerVersion);
        this.alreadySyncedRelativePaths = alreadySyncedRelativePaths;
    }

    /** Entries left out of the last {@link #build()} call, and why. Only the offending
     * entry (a folder with everything under it) is left out; a rescan re-checks it. */
    public List<RefusedEntry> refusedEntries() {
        return List.copyOf(refused);
    }

    /** Files that kept changing across every retry and were left out of the manifest
     * (design doc §5: "a changing file is retried"). */
    public List<String> changingFiles() {
        return List.copyOf(retriedAndGaveUp);
    }

    /** In-folder symlinks whose target resolves outside the folder root, so they were left
     * out of the manifest entirely (design doc: "links pointing outside the folder are
     * skipped") -- distinct from a broken symlink, which is a {@link #refusedEntries()}. */
    public List<String> skippedLinks() {
        return List.copyOf(skippedLinks);
    }

    /** @throws UnreadableRootException if the root is missing, not a directory, or cannot
     *                                   be listed -- never returns an empty manifest for it */
    public TMetadata build() {
        refused.clear();
        retriedAndGaveUp.clear();
        skippedLinks.clear();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new UnreadableRootException(root);
        }
        List<TFileMetadata> entries = new ArrayList<>();
        try {
            walk(root, "", entries);
        } catch (IOException e) {
            throw new UnreadableRootException(root, e);
        }

        MessageDigest folderDigest = newSha256();
        entries.sort(Comparator.comparing(f -> f.getFolderPath() + "/" + f.getNameWithExtension()));
        for (TFileMetadata f : entries) {
            folderDigest.update(f.getCheckSum().toByteArray());
        }

        return TMetadata.newBuilder()
                .setId(UUID.randomUUID().toString())
                .setVersion(1)
                .setCheckSum(ByteString.copyFrom(folderDigest.digest()))
                .setChunkerVersion(chunkerVersion.id())
                .addAllFiles(entries)
                .build();
    }

    private void walk(Path dir, String relativeDir, List<TFileMetadata> out) throws IOException {
        List<Path> children = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                children.add(p);
            }
        } catch (IOException e) {
            if (relativeDir.isEmpty()) {
                throw new UnreadableRootException(root, e);
            }
            refused.add(new RefusedEntry(relativeDir, "folder could not be listed: " + e.getMessage()));
            return;
        }

        // Case-clash detection among siblings of this directory.
        resolveCaseClashes(children, relativeDir);

        for (Path child : children) {
            String name = child.getFileName().toString();
            String refusalReason = WindowsNameValidator.validate(name);
            if (refusalReason != null) {
                refused.add(new RefusedEntry(join(relativeDir, name), refusalReason));
                continue;
            }
            if (caseClashLosers.contains(child)) {
                refused.add(new RefusedEntry(join(relativeDir, name), "case-only clash with a sibling name"));
                continue;
            }

            try {
                processEntry(child, relativeDir, name, out);
            } catch (IOException e) {
                refused.add(new RefusedEntry(join(relativeDir, name), "could not be read: " + e.getMessage()));
            }
        }
    }

    private final Set<Path> caseClashLosers = new java.util.HashSet<>();

    private void resolveCaseClashes(List<Path> children, String relativeDir) {
        caseClashLosers.clear();
        java.util.Map<String, List<Path>> byFold = new java.util.LinkedHashMap<>();
        for (Path child : children) {
            String name = child.getFileName().toString();
            byFold.computeIfAbsent(WindowsNameValidator.caseFold(name), k -> new ArrayList<>()).add(child);
        }
        for (List<Path> group : byFold.values()) {
            if (group.size() < 2) {
                continue;
            }
            Path winner = group.get(0);
            String winnerRel = join(relativeDir, winner.getFileName().toString());
            boolean winnerSynced = alreadySyncedRelativePaths.contains(winnerRel);
            for (int i = 1; i < group.size(); i++) {
                Path candidate = group.get(i);
                String candidateRel = join(relativeDir, candidate.getFileName().toString());
                boolean candidateSynced = alreadySyncedRelativePaths.contains(candidateRel);
                String winnerName = WindowsNameValidator.pickCaseClashWinner(
                        winner.getFileName().toString(), winnerSynced,
                        candidate.getFileName().toString(), candidateSynced);
                if (winnerName.equals(candidate.getFileName().toString())) {
                    caseClashLosers.add(winner);
                    winner = candidate;
                    winnerSynced = candidateSynced;
                } else {
                    caseClashLosers.add(candidate);
                }
            }
        }
    }

    private void processEntry(Path child, String relativeDir, String name, List<TFileMetadata> out) throws IOException {
        String relativePath = join(relativeDir, name);

        if (Files.isSymbolicLink(child)) {
            handleSymlink(child, relativeDir, name, relativePath, out);
            return;
        }

        if (Files.isDirectory(child)) {
            TFileMetadata.Builder dirEntry = TFileMetadata.newBuilder()
                    .setId(UUID.randomUUID().toString())
                    .setFolderPath(relativeDir)
                    .setNameWithExtension(name)
                    .setEntryType(EEntryType.E_ENTRY_TYPE_DIRECTORY)
                    .setCheckSum(ByteString.EMPTY);
            out.add(dirEntry.build());
            walk(child, relativePath, out);
            return;
        }

        if (Files.isRegularFile(child)) {
            TFileMetadata fileEntry = buildFileEntry(child, relativeDir, name);
            if (fileEntry != null) {
                out.add(fileEntry);
            }
            return;
        }

        refused.add(new RefusedEntry(relativePath, "not a regular file, directory or symlink"));
    }

    private void handleSymlink(Path link, String relativeDir, String name, String relativePath, List<TFileMetadata> out) throws IOException {
        Path target;
        try {
            target = link.toRealPath();
        } catch (IOException e) {
            refused.add(new RefusedEntry(relativePath, "broken symlink: " + e.getMessage()));
            return;
        }
        Path realRoot = root.toRealPath();
        if (!target.startsWith(realRoot)) {
            // Links pointing outside the folder are skipped (design doc scope line).
            skippedLinks.add(relativePath);
            return;
        }
        Path rawTarget = Files.readSymbolicLink(link);
        boolean executable = isExecutable(link);
        TFileMetadata entry = TFileMetadata.newBuilder()
                .setId(UUID.randomUUID().toString())
                .setFolderPath(relativeDir)
                .setNameWithExtension(name)
                .setEntryType(EEntryType.E_ENTRY_TYPE_SYMLINK)
                .setCheckSum(ByteString.EMPTY)
                .setSymlinkTarget(rawTarget.toString())
                .setExecutable(executable)
                .build();
        out.add(entry);
    }

    private TFileMetadata buildFileEntry(Path file, String relativeDir, String name) throws IOException {
        List<Chunk> chunks;
        long size;
        long modifiedMillis;
        boolean executable;
        int attempts = 0;
        while (true) {
            attempts++;
            long sizeBefore = Files.size(file);
            long mtimeBefore = Files.getLastModifiedTime(file).toMillis();
            try (InputStream in = Files.newInputStream(file)) {
                chunks = chunker.chunk(in);
            }
            long bytesRead = chunks.stream().mapToLong(Chunk::length).sum();
            long sizeAfter = Files.size(file);
            long mtimeAfter = Files.getLastModifiedTime(file).toMillis();
            if (sizeBefore == sizeAfter && mtimeBefore == mtimeAfter && bytesRead == sizeAfter) {
                size = sizeAfter;
                modifiedMillis = mtimeAfter;
                executable = isExecutable(file);
                break;
            }
            if (attempts >= CHANGING_FILE_MAX_ATTEMPTS) {
                retriedAndGaveUp.add(join(relativeDir, name));
                return null;
            }
        }

        MessageDigest fileDigest = newSha256();
        TFileMetadata.Builder entry = TFileMetadata.newBuilder()
                .setId(UUID.randomUUID().toString())
                .setFolderPath(relativeDir)
                .setNameWithExtension(name)
                .setEntryType(EEntryType.E_ENTRY_TYPE_FILE)
                .setSize(size)
                .setModifiedTimeMillis(modifiedMillis)
                .setExecutable(executable);

        for (Chunk chunk : chunks) {
            fileDigest.update(chunk.hash());
            entry.addChunks(TFileChunkMetadata.newBuilder()
                    .setId(chunk.hexId())
                    .setCheckSum(ByteString.copyFrom(chunk.hash()))
                    .setLength(chunk.length())
                    .build());
        }
        entry.setCheckSum(ByteString.copyFrom(fileDigest.digest()));
        return entry.build();
    }

    private static boolean isExecutable(Path path) {
        try {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(path, LinkOption.NOFOLLOW_LINKS);
            return perms.contains(PosixFilePermission.OWNER_EXECUTE);
        } catch (UnsupportedOperationException | IOException e) {
            return false;
        }
    }

    private static String join(String relativeDir, String name) {
        return relativeDir.isEmpty() ? name : relativeDir + "/" + name;
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
