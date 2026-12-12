package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ManagedChannel;
import io.grpc.MethodDescriptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

/** A real server and up to three devices syncing the same folder "Docs", for the lesson tests. */
abstract class SyncDevicesTestBase {

    static final String FOLDER_ID = "6a1f0c34-5b7e-4d2a-9c11-0e4b7d2f8a90";
    static final FolderSync.Progress QUIET = (done, total) -> { };

    /** One device: its folder, its sync and the free space its disk reports. */
    final class Device {
        final String name;
        final Path dir;
        final Path state;
        final ManagedChannel channel;
        final TDeviceCredentials credentials;
        final AtomicLong freeBytes = new AtomicLong(Long.MAX_VALUE);
        FolderRecord folder;
        FolderSync sync;

        Device(String name, Clock clock) throws Exception {
            this.name = name;
            this.dir = Files.createDirectories(tmp.resolve(name + "/Docs"));
            this.state = tmp.resolve(name + "-state");
            this.channel = server.channel();
            this.folder = record();
            this.credentials = server.enroll(name);
            this.sync = new FolderSync(channel, credentials, state, clock, p -> freeBytes.get());
        }

        FolderRecord record(String... excludes) {
            return new FolderRecord(FOLDER_ID, "Docs", dir, List.of(excludes), true, FolderRecord.DEFAULT_SEND_DELAY);
        }

        FolderSync.Outcome sync() throws Exception {
            return sync.sync(folder, QUIET);
        }

        Path file(String relative) {
            return dir.resolve(relative);
        }

        String read(String relative) throws Exception {
            return Files.readString(dir.resolve(relative));
        }

        /** Names of every file and folder under the folder, relative and sorted. */
        List<String> names() throws Exception {
            return namesUnder(dir);
        }
    }

    @TempDir
    Path tmp;

    TestSyncServer server;
    Device pc;
    Device laptop;
    Device tablet;
    private final List<Device> all = new ArrayList<>();

    @BeforeEach
    void startServer() throws Exception {
        server = new TestSyncServer(tmp.resolve("server"));
        pc = device("pc", Clock.systemUTC());
        laptop = device("laptop", Clock.systemUTC());
    }

    @AfterEach
    void stopServer() {
        all.forEach(d -> d.channel.shutdownNow());
        server.close();
    }

    Device device(String name, Clock clock) throws Exception {
        Device d = new Device(name, clock);
        all.add(d);
        return d;
    }

    Device third() throws Exception {
        if (tablet == null) {
            tablet = device("tablet", Clock.systemUTC());
        }
        return tablet;
    }

    Path onServer(String relative) {
        return server.files.resolve("Docs").resolve(relative);
    }

    static Clock ahead(Duration by) {
        return Clock.offset(Clock.systemUTC(), by);
    }

    static long now() {
        return System.currentTimeMillis();
    }

    static void write(Path file, String text, long mtime) throws Exception {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.fromMillis(mtime));
    }

    static List<String> namesUnder(Path dir) throws Exception {
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> !p.equals(dir)).map(p -> dir.relativize(p).toString()).sorted().toList();
        }
    }

    long serverVersion() throws Exception {
        return pc.sync.manifest(FOLDER_ID).getManifest().getVersion();
    }

    interface Action {
        void run() throws Exception;
    }

    /** Runs the action once, just before the first call of the given method goes out. */
    static ClientInterceptor beforeCall(MethodDescriptor<?, ?> wanted, AtomicBoolean done, Action action) {
        return new ClientInterceptor() {
            @Override
            public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                         Channel next) {
                if (method.equals(wanted) && done.compareAndSet(false, true)) {
                    try {
                        action.run();
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }
                return next.newCall(method, options);
            }
        };
    }

    static void deleteTree(Path root) throws Exception {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : s.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }
}
