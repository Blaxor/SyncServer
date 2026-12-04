package ro.deiutzentertainment.nodefilesync.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Usable bytes on the filesystem holding a path. Tests replace it to simulate a full disk. */
@FunctionalInterface
public interface FreeSpace {

    FreeSpace DISK = path -> {
        Path p = path;
        while (p != null && !Files.exists(p)) {
            p = p.getParent();
        }
        return p == null ? Long.MAX_VALUE : Files.getFileStore(p).getUsableSpace();
    };

    long usableBytes(Path path) throws IOException;
}
