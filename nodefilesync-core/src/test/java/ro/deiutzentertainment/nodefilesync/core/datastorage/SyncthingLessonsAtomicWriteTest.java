package ro.deiutzentertainment.nodefilesync.core.datastorage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsAtomicWriteTest {

    @TempDir
    Path tmp;

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static List<String> names(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void parallelWritesToOneTargetNeverFailAndLeaveOneCompleteFile() throws Exception {
        Path target = tmp.resolve("index.pb");
        int writers = 8;
        ExecutorService pool = Executors.newFixedThreadPool(writers);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Void>> results = new ArrayList<>();
        for (int i = 0; i < writers; i++) {
            byte[] content = bytes(("writer-" + i + "-").repeat(5000));
            Callable<Void> task = () -> {
                go.await();
                for (int n = 0; n < 20; n++) {
                    AtomicFiles.writeAtomic(target, content);
                }
                return null;
            };
            results.add(pool.submit(task));
        }
        go.countDown();
        for (Future<Void> f : results) {
            f.get();
        }
        pool.shutdown();

        byte[] finalContent = Files.readAllBytes(target);
        String text = new String(finalContent, StandardCharsets.UTF_8);
        assertTrue(text.matches("(writer-\\d-)+"));
        assertEquals(1, names(tmp).size(), names(tmp).toString());
    }

    @Test
    void writesToNamesDifferingOnlyByCaseKeepTheirOwnContent() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<?> upper = pool.submit((Callable<Void>) () -> {
            AtomicFiles.writeAtomic(tmp.resolve("Save.dat"), bytes("upper"));
            return null;
        });
        Future<?> lower = pool.submit((Callable<Void>) () -> {
            AtomicFiles.writeAtomic(tmp.resolve("save.dat"), bytes("lower"));
            return null;
        });
        upper.get();
        lower.get();
        pool.shutdown();

        assertEquals("upper", Files.readString(tmp.resolve("Save.dat")));
        assertEquals("lower", Files.readString(tmp.resolve("save.dat")));
    }

    @Test
    void overwriteReplacesPreviousContentCompletely() throws IOException {
        Path target = tmp.resolve("config.pb");
        AtomicFiles.writeAtomic(target, bytes("a long first version of the content"));
        AtomicFiles.writeAtomic(target, bytes("short"));

        assertArrayEquals(bytes("short"), Files.readAllBytes(target));
        assertEquals(List.of("config.pb"), names(tmp));
    }

    @Test
    void writeIntoUnwritableDirectoryFailsAndKeepsPreviousFile() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("state"));
        Path target = dir.resolve("registry.pb");
        AtomicFiles.writeAtomic(target, bytes("good"));
        Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assertThrows(IOException.class, () -> AtomicFiles.writeAtomic(target, bytes("new")));
            assertArrayEquals(bytes("good"), Files.readAllBytes(target));
            assertEquals(List.of("registry.pb"), names(dir));
        } finally {
            Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    @Test
    void failedReplaceOverNonEmptyDirectoryRemovesItsTempFileAndKeepsTheDirectory() throws IOException {
        Path target = Files.createDirectories(tmp.resolve("occupied"));
        Files.writeString(target.resolve("inner.txt"), "keep");

        assertThrows(IOException.class, () -> AtomicFiles.writeAtomic(target, bytes("data")));

        assertEquals("keep", Files.readString(target.resolve("inner.txt")));
        assertEquals(List.of("occupied"), names(tmp));
    }

    @Test
    void leftoverTempFileFromEarlierRunDoesNotBlockTheNextWrite() throws IOException {
        Path target = tmp.resolve("state.pb");
        Files.writeString(tmp.resolve("state.pb-123456.tmp"), "half written");

        AtomicFiles.writeAtomic(target, bytes("fresh"));

        assertEquals("fresh", Files.readString(target));
    }

    @Test
    void leftoverTempFileFromEarlierRunIsRemovedByTheNextWrite() throws IOException {
        Path leftover = tmp.resolve("state.pb-123456.tmp");
        Files.writeString(leftover, "half written");
        Files.setLastModifiedTime(leftover, FileTime.from(Instant.now().minusSeconds(300)));

        AtomicFiles.writeAtomic(tmp.resolve("state.pb"), bytes("fresh"));

        assertFalse(Files.exists(leftover));
    }

    @Test
    void youngTempFileOfAnotherWriterIsNotRemoved() throws IOException {
        Path other = tmp.resolve("state.pb-123456.tmp");
        Files.writeString(other, "being written");

        AtomicFiles.writeAtomic(tmp.resolve("state.pb"), bytes("fresh"));

        assertEquals("being written", Files.readString(other));
    }

    @Test
    void concurrentWritesOfOneTargetAllSucceed() throws Exception {
        Path target = tmp.resolve("state.pb");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> results = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                int n = i;
                results.add(pool.submit(() -> {
                    AtomicFiles.writeAtomic(target, bytes("v" + n));
                    return null;
                }));
            }
            for (Future<?> f : results) {
                f.get();
            }
        } finally {
            pool.shutdownNow();
        }
        assertEquals(List.of("state.pb"), names(tmp));
    }

    @Test
    void writeThroughSymlinkedTargetKeepsTheLink() throws IOException {
        Path real = tmp.resolve("real-state.pb");
        Files.writeString(real, "old");
        Path link = tmp.resolve("state.pb");
        Files.createSymbolicLink(link, real);

        AtomicFiles.writeAtomic(link, bytes("new"));

        assertTrue(Files.isSymbolicLink(link));
        assertEquals("new", Files.readString(real));
    }
}
