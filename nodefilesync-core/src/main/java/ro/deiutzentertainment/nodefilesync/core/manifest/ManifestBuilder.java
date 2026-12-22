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
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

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
    private final Predicate<String> skipContentsOf;
    private final HashMemory hashes;
    private final Set<Path> filesSeen = new HashSet<>();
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
        this(root, chunkerVersion, alreadySyncedRelativePaths, path -> false);
    }

    /**
     * @param skipContentsOf decides, from a folder's relative path, whether its contents are
     *                       left unread (the folder entry itself is still listed)
     */
    public ManifestBuilder(Path root, ChunkerVersion chunkerVersion, Set<String> alreadySyncedRelativePaths,
                           Predicate<String> skipContentsOf) {
        this(root, chunkerVersion, alreadySyncedRelativePaths, skipContentsOf, new HashMemory());
    }

    /**
     * @param hashes remembers file hashes between scans: a file whose size and modification time
     *               are unchanged since a scan that used the same memory is not read again
     */
    public ManifestBuilder(Path root, ChunkerVersion chunkerVersion, Set<String> alreadySyncedRelativePaths,
                           Predicate<String> skipContentsOf, HashMemory hashes) {
        this.hashes = hashes;
        this.root = root;
        this.chunkerVersion = chunkerVersion;
        this.chunker = new FastCdcChunker(chunkerVersion);
        this.alreadySyncedRelativePaths = alreadySyncedRelativePaths;
        this.skipContentsOf = skipContentsOf;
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
        filesSeen.clear();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new UnreadableRootException(root);
        }
        List<TFileMetadata> entries = new ArrayList<>();
        try {
            walkAll(entries);
        } catch (IOException e) {
            throw new UnreadableRootException(root, e);
        }
        hashes.keepOnly(root, filesSeen);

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

    /** A folder still to be listed: where it is on disk and its normalized path from the root. */
    private record PendingDir(Path dir, String relativeDir) {
    }

    /** Lists folders one after the other from an explicit work list, so tree depth is not limited by the call stack. */
    private void walkAll(List<TFileMetadata> out) throws IOException {
        Deque<PendingDir> pending = new ArrayDeque<>();
        pending.push(new PendingDir(root, ""));
        while (!pending.isEmpty()) {
            PendingDir next = pending.pop();
            walk(next.dir(), next.relativeDir(), out, pending);
        }
    }

    private void walk(Path dir, String relativeDir, List<TFileMetadata> out,
                      Deque<PendingDir> pending) throws IOException {
        List<Path> children = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                children.add(p);
            }
        } catch (IOException e) {
            if (relativeDir.isEmpty()) {
                throw new UnreadableRootException(root, e);
            }
            if (e instanceof NoSuchFileException) {
                return; // the folder vanished after it was listed
            }
            refused.add(new RefusedEntry(relativeDir, "folder could not be listed: " + e.getMessage()));
            return;
        }

        // Fixed order: when two names are the same after Unicode normalisation, the first in byte order wins.
        children.sort(Comparator.comparing(ManifestBuilder::rawNameBytes, Arrays::compareUnsigned));
        Set<Path> caseClashLosers = resolveCaseClashes(children, relativeDir);

        for (Path child : children) {
            String name = normalizedName(child);
            String refusalReason = WindowsNameValidator.validate(name);
            if (refusalReason != null) {
                refused.add(new RefusedEntry(join(relativeDir, name), refusalReason));
                continue;
            }
            if (caseClashLosers.contains(child)) {
                refused.add(new RefusedEntry(join(relativeDir, name), CLASH_REASON));
                continue;
            }

            try {
                processEntry(child, relativeDir, name, out, pending);
            } catch (NoSuchFileException e) {
                // The entry disappeared while it was being scanned: it is simply not there.
            } catch (IOException e) {
                if (Files.exists(child, LinkOption.NOFOLLOW_LINKS)) {
                    refused.add(new RefusedEntry(join(relativeDir, name), "could not be read: " + e.getMessage()));
                }
            }
        }
    }

    private static final String CLASH_REASON =
            "clash with a sibling name that differs only in case or Unicode form";

    private static byte[] rawNameBytes(Path child) {
        return child.getFileName().toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String normalizedName(Path child) {
        return Normalizer.normalize(child.getFileName().toString(), Normalizer.Form.NFC);
    }

    private Set<Path> resolveCaseClashes(List<Path> children, String relativeDir) {
        Set<Path> caseClashLosers = new HashSet<>();
        Map<String, List<Path>> byFold = new LinkedHashMap<>();
        for (Path child : children) {
            byFold.computeIfAbsent(WindowsNameValidator.caseFold(normalizedName(child)), k -> new ArrayList<>())
                    .add(child);
        }
        for (List<Path> group : byFold.values()) {
            if (group.size() < 2) {
                continue;
            }
            Path winner = group.get(0);
            String winnerRel = join(relativeDir, normalizedName(winner));
            boolean winnerSynced = alreadySyncedRelativePaths.contains(winnerRel);
            for (int i = 1; i < group.size(); i++) {
                Path candidate = group.get(i);
                String candidateRel = join(relativeDir, normalizedName(candidate));
                boolean candidateSynced = alreadySyncedRelativePaths.contains(candidateRel);
                String winnerName = WindowsNameValidator.pickCaseClashWinner(
                        normalizedName(winner), winnerSynced,
                        normalizedName(candidate), candidateSynced);
                if (!normalizedName(candidate).equals(normalizedName(winner))
                        && winnerName.equals(normalizedName(candidate))) {
                    caseClashLosers.add(winner);
                    winner = candidate;
                    winnerSynced = candidateSynced;
                } else {
                    caseClashLosers.add(candidate);
                }
            }
        }
        return caseClashLosers;
    }

    private void processEntry(Path child, String relativeDir, String name, List<TFileMetadata> out,
                              Deque<PendingDir> pending) throws IOException {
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
            if (!skipContentsOf.test(relativePath)) {
                pending.push(new PendingDir(child, relativePath));
            }
            return;
        }

        if (Files.isRegularFile(child)) {
            TFileMetadata fileEntry = buildFileEntry(child, relativeDir, name);
            if (fileEntry != null) {
                out.add(fileEntry);
            }
            return;
        }

        if (Files.exists(child, LinkOption.NOFOLLOW_LINKS)) {
            refused.add(new RefusedEntry(relativePath, "not a regular file, directory or symlink"));
        }
    }

    private void handleSymlink(Path link, String relativeDir, String name, String relativePath, List<TFileMetadata> out) throws IOException {
        Path target;
        try {
            target = link.toRealPath();
        } catch (IOException e) {
            if (Files.exists(link, LinkOption.NOFOLLOW_LINKS)) {
                refused.add(new RefusedEntry(relativePath, "broken symlink: " + e.getMessage()));
            }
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
        BasicFileAttributes first = Files.readAttributes(file, BasicFileAttributes.class);
        TFileMetadata known = hashes.find(file, first.size(), first.lastModifiedTime());
        if (known != null) {
            // Unchanged size and time: reuse the remembered entry without reading the file.
            filesSeen.add(file);
            return known.toBuilder().setId(UUID.randomUUID().toString()).setExecutable(isExecutable(file)).build();
        }
        List<Chunk> chunks;
        FileTime modifiedTime;
        long size;
        long modifiedMillis;
        boolean executable;
        int attempts = 0;
        while (true) {
            attempts++;
            BasicFileAttributes before = Files.readAttributes(file, BasicFileAttributes.class);
            try (InputStream in = Files.newInputStream(file)) {
                chunks = chunker.chunk(in);
            }
            long bytesRead = chunks.stream().mapToLong(Chunk::length).sum();
            BasicFileAttributes after = Files.readAttributes(file, BasicFileAttributes.class);
            if (before.size() == after.size() && before.lastModifiedTime().equals(after.lastModifiedTime())
                    && bytesRead == after.size()) {
                size = after.size();
                modifiedTime = after.lastModifiedTime();
                modifiedMillis = modifiedTime.toMillis();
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
        TFileMetadata built = entry.build();
        hashes.remember(file, size, modifiedTime, built);
        filesSeen.add(file);
        return built;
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
