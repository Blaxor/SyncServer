package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Random edits, deletes, restarts and network cuts on three devices, then syncing until nothing moves: every device
 * and the server share must end up identical. The seed is printed; run one seed again with
 * {@code -Dnodefilesync.randomSeed=<seed>}.
 */
class DeletionRandomRunTest extends SyncDevicesTestBase {

    private static final long[] SEEDS = {20261212L, 7L, 424242L, 99L};
    private static final String[] PATHS = {"a.txt", "b.txt", "c.txt", "d1/x.txt", "d1/y.txt", "d1/deep/z.txt",
            "d2/x.txt", "d2/w.txt"};
    private static final String[] DIRS = {"d1", "d2", "d1/deep"};
    private static final int STEPS = 70;

    private enum Kind { EDIT, DELETE_FILE, DELETE_FOLDER, SYNC, RESTART, CUT, SYNC_CUT_SHORT }

    private record Step(int device, Kind kind, int target, int bytes) {
    }

    /** One device and the switch that makes its calls to the server fail. */
    private static final class Node {
        final Device device;
        final AtomicInteger calls = new AtomicInteger(Integer.MAX_VALUE);
        final Channel channel;
        boolean cut;

        Node(Device device) {
            this.device = device;
            ClientInterceptor interceptor = new ClientInterceptor() {
                @Override
                public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                             Channel next) {
                    if (calls.getAndDecrement() <= 0) {
                        calls.set(0);
                        throw new StatusRuntimeException(Status.UNAVAILABLE);
                    }
                    return next.newCall(method, options);
                }
            };
            this.channel = ClientInterceptors.intercept(device.channel, interceptor);
            restart();
        }

        void restart() {
            device.sync = new FolderSync(channel, device.credentials, device.state, Clock.systemUTC(),
                    p -> Long.MAX_VALUE);
        }
    }

    /** The whole run for a seed, decided before anything is executed so the same seed is the same run. */
    static List<Step> plan(long seed, boolean withCuts) {
        Random random = new Random(seed);
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < STEPS; i++) {
            int device = random.nextInt(3);
            int roll = random.nextInt(100);
            Kind kind;
            if (roll < 32) {
                kind = Kind.EDIT;
            } else if (roll < 50) {
                kind = Kind.DELETE_FILE;
            } else if (roll < 56) {
                kind = Kind.DELETE_FOLDER;
            } else if (roll < 84) {
                kind = Kind.SYNC;
            } else if (roll < 92 || !withCuts) {
                kind = Kind.RESTART;
            } else if (roll < 96) {
                kind = Kind.CUT;
            } else {
                kind = Kind.SYNC_CUT_SHORT;
            }
            int target = kind == Kind.DELETE_FOLDER ? random.nextInt(DIRS.length) : random.nextInt(PATHS.length);
            steps.add(new Step(device, kind, target, 1 + random.nextInt(40)));
        }
        return steps;
    }

    /** The seeds run every time, or the one given on the command line. */
    static java.util.stream.LongStream seeds() {
        String given = System.getProperty("nodefilesync.randomSeed");
        if (given != null && !given.isBlank()) {
            return java.util.stream.LongStream.of(Long.parseLong(given.trim()));
        }
        return java.util.Arrays.stream(SEEDS);
    }

    @Test
    void theSamePlanComesFromTheSameSeedAndAnotherPlanFromAnotherSeed() {
        assertEquals(plan(1234L, true), plan(1234L, true));
        assertNotEquals(plan(1234L, true), plan(1235L, true));
        assertEquals(STEPS, plan(1234L, false).size());
        assertTrue(plan(1234L, false).stream().noneMatch(s -> s.kind() == Kind.CUT || s.kind() == Kind.SYNC_CUT_SHORT));
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void devicesConvergeAfterRandomEditsDeletesAndRestarts(long seed) throws Exception {
        runAndCheck(seed, false);
    }

    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    void devicesConvergeAfterRandomEditsDeletesRestartsAndNetworkCuts(long seed) throws Exception {
        runAndCheck(seed, true);
    }

    private void runAndCheck(long seed, boolean withCuts) throws Exception {
        System.out.println("random run: seed=" + seed + " cuts=" + withCuts);
        List<String> log = new ArrayList<>();
        try {
            execute(seed, withCuts, log);
        } catch (Throwable t) {
            throw new AssertionError("random run failed, seed=" + seed + " cuts=" + withCuts + "\n"
                    + String.join("\n", log), t);
        }
    }

    private void execute(long seed, boolean withCuts, List<String> log) throws Exception {
        List<Node> nodes = new ArrayList<>(List.of(new Node(pc), new Node(laptop), new Node(third())));
        for (Node n : nodes) {
            Files.writeString(n.device.file(".nodefilesync-folder-id"), FOLDER_ID);
        }
        write(pc.file("a.txt"), "start", now() - 3_600_000);
        write(pc.file("d1/x.txt"), "start", now() - 3_600_000);
        write(pc.file("d2/w.txt"), "start", now() - 3_600_000);
        for (Node n : nodes) {
            n.device.sync();
        }

        long base = now() - 3_000_000;
        int number = 0;
        for (Step step : plan(seed, withCuts)) {
            number++;
            Node node = nodes.get(step.device());
            Device d = node.device;
            log.add(number + " " + d.name + " " + step.kind() + " "
                    + (step.kind() == Kind.DELETE_FOLDER ? DIRS[step.target()] : PATHS[step.target()]));
            switch (step.kind()) {
                case EDIT -> write(d.file(PATHS[step.target()]), "x".repeat(step.bytes()) + number,
                        base + number * 2000L);
                case DELETE_FILE -> Files.deleteIfExists(d.file(PATHS[step.target()]));
                case DELETE_FOLDER -> deleteTree(d.file(DIRS[step.target()]));
                case SYNC -> syncIgnoringCuts(node);
                case RESTART -> node.restart();
                case CUT -> node.calls.set(0);
                case SYNC_CUT_SHORT -> {
                    node.calls.set(1 + step.bytes() % 6);
                    syncIgnoringCuts(node);
                    node.calls.set(0);
                }
                default -> throw new IllegalStateException();
            }
        }

        for (Node n : nodes) {
            n.calls.set(Integer.MAX_VALUE);
            n.restart();
        }
        boolean quiet = false;
        for (int round = 0; round < 10 && !quiet; round++) {
            quiet = true;
            for (Node n : nodes) {
                FolderSync.Outcome o = n.device.sync();
                if (o.entriesSent() + o.entriesReceived() + o.deletionsSent() + o.deletionsApplied() != 0) {
                    quiet = false;
                }
            }
        }
        assertTrue(quiet, "the devices were still exchanging changes after 10 rounds");

        Map<String, String> first = contents(pc.dir);
        assertEquals(first, contents(laptop.dir), "laptop differs from pc");
        assertEquals(first, contents(tablet.dir), "tablet differs from pc");
        assertEquals(first, contents(server.files.resolve("Docs")), "the server share differs from pc");
        assertEquals(pc.names(), laptop.names(), "folders differ between pc and laptop");
        assertEquals(pc.names(), tablet.names(), "folders differ between pc and tablet");
        assertFalse(pc.names().stream().anyMatch(n -> n.contains("nodefilesync-tmp")), "a temporary file was left");
    }

    private void syncIgnoringCuts(Node node) throws Exception {
        try {
            node.device.sync();
        } catch (StatusRuntimeException e) {
            assertEquals(Status.Code.UNAVAILABLE, e.getStatus().getCode(), "only a cut may stop a sync");
        }
    }

    /** Every regular file of the share by relative path, with its text, leaving out the folder marker. */
    private static Map<String, String> contents(Path dir) throws Exception {
        Map<String, String> found = new TreeMap<>();
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.filter(Files::isRegularFile).toList()) {
                String name = dir.relativize(p).toString();
                if (!name.equals(".nodefilesync-folder-id")) {
                    found.put(name, Files.readString(p));
                }
            }
        }
        return found;
    }
}
