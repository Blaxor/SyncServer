package ro.deiutzentertainment.nodefilesync.core.watch;

import java.io.IOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;

/**
 * Watches a folder and every folder below it, including folders created later, and reports the relative path
 * of each entry that was created, changed or removed. A path of "" means events were lost or the root went away
 * and the whole folder must be looked at again. The folder's marker file and temporary space are never reported.
 */
public final class FolderWatcher implements AutoCloseable {

    private static final System.Logger LOG = System.getLogger(FolderWatcher.class.getName());

    private final Path root;
    private final WatchService service;
    private final Consumer<String> listener;
    private final Map<WatchKey, Path> directories = new HashMap<>();
    private final Thread thread;
    private volatile boolean broken;

    private FolderWatcher(Path root, WatchService service, Consumer<String> listener) {
        this.root = root;
        this.service = service;
        this.listener = listener;
        this.thread = new Thread(this::run, "watch-" + root.getFileName());
        this.thread.setDaemon(true);
    }

    /** Starts watching; fails when the folder is missing or the system cannot watch it. */
    public static FolderWatcher start(Path root, Consumer<String> listener) throws IOException {
        Path absolute = root.toAbsolutePath().normalize();
        WatchService service = absolute.getFileSystem().newWatchService();
        FolderWatcher watcher = new FolderWatcher(absolute, service, listener);
        try {
            watcher.register(absolute, false);
        } catch (IOException | RuntimeException e) {
            service.close();
            throw e;
        }
        watcher.thread.start();
        return watcher;
    }

    /** True when the watcher stopped on its own, for example because the folder was removed. */
    public boolean broken() {
        return broken;
    }

    @Override
    public void close() {
        try {
            service.close();
        } catch (IOException e) {
            // closing a watch that is already gone changes nothing
        }
    }

    private void run() {
        try {
            while (true) {
                WatchKey key = service.take();
                Path dir;
                synchronized (directories) {
                    dir = directories.get(key);
                }
                for (WatchEvent<?> event : key.pollEvents()) {
                    try {
                        handle(dir, event);
                    } catch (RuntimeException e) {
                        LOG.log(System.Logger.Level.WARNING, "the watch listener failed for " + root, e);
                        reportFullRescan();
                    }
                }
                if (!key.reset()) {
                    synchronized (directories) {
                        directories.remove(key);
                    }
                    if (dir != null && dir.equals(root)) {
                        broken = true;
                        listener.accept("");
                    }
                }
            }
        } catch (ClosedWatchServiceException | InterruptedException e) {
            // stopped on purpose
        }
    }

    private void reportFullRescan() {
        try {
            listener.accept("");
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "the watch listener failed again for " + root, e);
        }
    }

    private void handle(Path dir, WatchEvent<?> event) {
        if (event.kind() == StandardWatchEventKinds.OVERFLOW || dir == null) {
            listener.accept("");
            return;
        }
        Path path = dir.resolve((Path) event.context());
        String relative = relative(path);
        if (ignored(relative)) {
            return;
        }
        listener.accept(relative);
        if (event.kind() == StandardWatchEventKinds.ENTRY_CREATE
                && Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
            try {
                register(path, true);
            } catch (IOException e) {
                listener.accept("");
            }
        }
    }

    /** Watches the folder and everything below it, and reports what is already inside the new folders. */
    private void register(Path start, boolean report) throws IOException {
        Files.walkFileTree(start, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (ignored(relative(dir))) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                WatchKey key = dir.register(service, StandardWatchEventKinds.ENTRY_CREATE,
                        StandardWatchEventKinds.ENTRY_DELETE, StandardWatchEventKinds.ENTRY_MODIFY);
                synchronized (directories) {
                    directories.put(key, dir);
                }
                if (report && !dir.equals(start)) {
                    listener.accept(relative(dir));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (report && !ignored(relative(file))) {
                    listener.accept(relative(file));
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException exc) throws IOException {
                if (file.equals(start)) {
                    throw exc;
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private String relative(Path path) {
        return root.relativize(path).toString().replace('\\', '/');
    }

    private static boolean ignored(String relative) {
        return FolderMarkerFile.isMarkerPath(relative) || relative.equals(FolderMarkerFile.IN_FOLDER_TEMP)
                || relative.startsWith(FolderMarkerFile.IN_FOLDER_TEMP + "/");
    }
}
