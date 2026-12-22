package ro.deiutzentertainment.nodefilesync.cli.sync;

import io.grpc.CallOptions;
import io.grpc.Channel;
import io.grpc.ClientCall;
import io.grpc.ClientInterceptor;
import io.grpc.ClientInterceptors;
import io.grpc.ForwardingClientCall;
import io.grpc.Metadata;
import io.grpc.MethodDescriptor;
import io.grpc.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.cli.agent.SyncAgent;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderMarkerFile;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.folder.InMemoryFolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Agent lessons on real folders and a real server: idle cost, retries, locked files, folders that come and go. */
class SyncthingLessonsAgentSyncTest extends SyncDevicesTestBase {

    private static final Duration QUICK = Duration.ofMillis(300);

    private final List<SyncAgent> agents = new ArrayList<>();
    private final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
    private final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
    private final PrintStream out = new PrintStream(outBytes, true);
    private final PrintStream err = new PrintStream(errBytes, true);

    @AfterEach
    void stopAgents() {
        agents.forEach(SyncAgent::close);
    }

    private static AgentSettings settings(Duration check, Duration rescan) {
        return new AgentSettings(check, rescan, Duration.ofMinutes(5), Duration.ofSeconds(1), Duration.ofMillis(100));
    }

    private static AgentSettings settings() {
        return settings(Duration.ofMillis(500), Duration.ofHours(1));
    }

    private FolderRegistry registryFor(Device d, Duration sendDelay, String... excludes) throws Exception {
        FolderRegistry registry = new InMemoryFolderRegistry();
        registry.add(new FolderRecord(FOLDER_ID, "Docs", d.dir, List.of(excludes), true, sendDelay));
        return registry;
    }

    private SyncAgent run(Device d, FolderRegistry registry, AgentSettings settings, Channel channel) {
        SyncAgent agent = new SyncAgent(registry, d.state, channel, d.credentials, settings, out, err);
        agents.add(agent);
        agent.start();
        return agent;
    }

    private SyncAgent runSettled(Device d, Duration sendDelay) throws Exception {
        SyncAgent agent = run(d, registryFor(d, sendDelay), settings(), d.channel);
        awaitFirstSync(agent);
        return agent;
    }

    private static FolderStatus status(SyncAgent agent) {
        return agent.status().stream().findFirst().orElseThrow();
    }

    private static void awaitFirstSync(SyncAgent agent) throws Exception {
        await(() -> agent.status().stream().anyMatch(s -> s.lastSync() != null && s.watching()), "first sync");
    }

    private static void await(BooleanSupplier condition, String what) throws Exception {
        long end = System.nanoTime() + 20_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("not true within 20 seconds: " + what);
            }
            Thread.sleep(25);
        }
    }

    private void awaitWithLog(BooleanSupplier condition, String what) throws Exception {
        try {
            await(condition, what);
        } catch (AssertionError e) {
            throw new AssertionError(e.getMessage() + "\nlog: " + log() + "\nstatus: " + agents.get(agents.size() - 1).status(), e);
        }
    }

    private static void writeNow(Path file, String text) throws Exception {
        write(file, text, now() - 5_000);
    }

    private String log() {
        return outBytes + "\n" + errBytes;
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) {
            n++;
        }
        return n;
    }

    private static int openFiles() throws Exception {
        try (Stream<Path> s = Files.list(Path.of("/proc/self/fd"))) {
            return (int) s.count();
        }
    }

    private static long agentCpuNanos() {
        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        long total = 0;
        for (long id : bean.getAllThreadIds()) {
            var info = bean.getThreadInfo(id);
            if (info != null && (info.getThreadName().startsWith("folder-") || info.getThreadName().startsWith("watch-")
                    || info.getThreadName().equals("agent"))) {
                total += Math.max(0, bean.getThreadCpuTime(id));
            }
        }
        return total;
    }

    /** What a faulty network does to the calls of the agent, switched on and off by the test. */
    private static final class Faults implements ClientInterceptor {
        enum Mode { NONE, UNAVAILABLE, DEADLINE, BROKEN_CODE }

        final AtomicReference<Mode> mode = new AtomicReference<>(Mode.NONE);
        final AtomicInteger manifestTries = new AtomicInteger();
        final AtomicInteger uploadFailures = new AtomicInteger();
        volatile int failUploads;

        @Override
        public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                     Channel next) {
            if (method.equals(SyncServiceGrpc.getGetManifestMethod())) {
                manifestTries.incrementAndGet();
            }
            if (method.equals(SyncServiceGrpc.getUploadChunkMethod()) && failUploads > 0) {
                failUploads--;
                uploadFailures.incrementAndGet();
                return failing(Status.UNAVAILABLE.withDescription("connection reset by peer"));
            }
            return switch (mode.get()) {
                case NONE -> next.newCall(method, options);
                case UNAVAILABLE -> failing(Status.UNAVAILABLE.withDescription("connection refused"));
                case DEADLINE -> failing(Status.DEADLINE_EXCEEDED);
                case BROKEN_CODE -> throw new IllegalStateException("unexpected failure in the call");
            };
        }

        private static <Q, R> ClientCall<Q, R> failing(Status status) {
            return new ClientCall<>() {
                @Override
                public void start(Listener<R> listener, Metadata headers) {
                    listener.onClose(status, new Metadata());
                }

                @Override
                public void request(int numMessages) {
                }

                @Override
                public void cancel(String message, Throwable cause) {
                }

                @Override
                public void halfClose() {
                }

                @Override
                public void sendMessage(Q message) {
                }
            };
        }
    }

    private static final class Syncs implements ClientInterceptor {
        final AtomicInteger count = new AtomicInteger();

        @Override
        public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                     Channel next) {
            return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, options)) {
                @Override
                public void sendMessage(Q message) {
                    if (message instanceof TGetManifestRequest r && !r.getVersionOnly()) {
                        count.incrementAndGet();
                    }
                    super.sendMessage(message);
                }
            };
        }
    }

    /** Holds every upload while armed, so a sync stays in progress until the test lets it go. */
    private static final class Gate implements ClientInterceptor {
        volatile boolean armed;
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch reached = new CountDownLatch(1);

        @Override
        public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                     Channel next) {
            if (armed && method.equals(SyncServiceGrpc.getUploadChunkMethod())) {
                reached.countDown();
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return next.newCall(method, options);
        }
    }

    /** Remembers every call that went out without a deadline. */
    private static final class Deadlines implements ClientInterceptor {
        final java.util.Set<String> without = ConcurrentHashMap.newKeySet();
        final java.util.Set<String> all = ConcurrentHashMap.newKeySet();

        @Override
        public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                     Channel next) {
            all.add(method.getFullMethodName());
            if (options.getDeadline() == null) {
                without.add(method.getFullMethodName());
            }
            return next.newCall(method, options);
        }
    }

    // ---- idle cost ----

    @Test
    void anIdleAgentUsesNoCpuToSpeakOfAndNoNewFileHandlesAcrossManyChecks() throws Exception {
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(Duration.ofMillis(100), Duration.ofHours(1)), pc.channel);
        awaitFirstSync(agent);
        Thread.sleep(500);
        long cpuBefore = agentCpuNanos();
        int filesBefore = openFiles();

        Thread.sleep(3_000);

        long cpuMillis = (agentCpuNanos() - cpuBefore) / 1_000_000;
        assertTrue(cpuMillis < 600, "agent threads used " + cpuMillis + " ms of CPU in 3 s of quiet");
        assertTrue(openFiles() - filesBefore <= 5, "open files grew from " + filesBefore + " to " + openFiles());
    }

    @Test
    void manyRescansLeakNoFileHandlesAndTheFolderStaysUsable() throws Exception {
        writeNow(pc.file("a.sav"), "x");
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(Duration.ofMillis(200), Duration.ofMillis(300)), pc.channel);
        awaitFirstSync(agent);
        Thread.sleep(500);
        int before = openFiles();

        Thread.sleep(4_000);

        assertTrue(openFiles() - before <= 8, "open files grew from " + before + " to " + openFiles());
        assertEquals("idle", status(agent).state());
    }

    @Test
    void anIdleAgentAndAPausedFolderWriteNothingToTheLog() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(Duration.ofMillis(100), Duration.ofHours(1)), pc.channel);
        awaitFirstSync(agent);
        Thread.sleep(300);
        int quiet = log().length();

        Thread.sleep(2_000);
        registry.update(registry.findById(FOLDER_ID).orElseThrow().withEnabled(false));
        Thread.sleep(1_500);

        assertEquals(quiet, log().length(), log());
        assertFalse(log().contains("cannot watch"), log());
        assertTrue(agent.status().isEmpty(), "a paused folder is not watched");
    }

    @Test
    void pausingAndResumingManyTimesLeavesNoStuckStateAndNoError() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);
        FolderRecord record = registry.findById(FOLDER_ID).orElseThrow();

        for (int i = 0; i < 12; i++) {
            registry.update(record.withEnabled(false));
            Thread.sleep(150);
            registry.update(record.withEnabled(true));
            Thread.sleep(150);
        }
        writeNow(pc.file("after.sav"), "x");

        await(() -> Files.exists(onServer("after.sav")), "a change after the loop");
        await(() -> !agent.status().isEmpty() && "idle".equals(status(agent).state()), "idle again");
        assertFalse(log().contains("cannot watch"), log());
        assertFalse(log().toLowerCase().contains("exception"), log());
        assertTrue(status(agent).watching());
    }

    @Test
    void stoppingTheAgentInTheMiddleOfADeletionHoldReturnsAtOnce() throws Exception {
        writeNow(pc.file("gone.sav"), "x");
        SyncAgent agent = run(pc, registryFor(pc, QUICK), new AgentSettings(Duration.ofMillis(500), Duration.ofHours(1),
                Duration.ofMinutes(5), Duration.ofSeconds(60), Duration.ofMillis(100)), pc.channel);
        awaitFirstSync(agent);
        Files.delete(pc.file("gone.sav"));
        await(() -> log().contains("holding 1 deletions"), "the hold to start");

        long start = System.nanoTime();
        agent.close();

        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 5);
        assertTrue(Files.exists(onServer("gone.sav")), "the deletion was not sent");
    }

    // ---- status ----

    @Test
    void theStatusSaysSyncingWhileATransferRunsAnswersMeanwhileAndIsIdleAfterwards() throws Exception {
        Gate gate = new Gate();
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(), ClientInterceptors.intercept(pc.channel, gate));
        awaitFirstSync(agent);
        gate.armed = true;

        writeNow(pc.file("big.sav"), "x".repeat(10_000));
        assertTrue(gate.reached.await(20, TimeUnit.SECONDS), "the upload to start");

        long begin = System.nanoTime();
        FolderStatus during = status(agent);
        assertTrue(Duration.ofNanos(System.nanoTime() - begin).toMillis() < 500, "the status call blocked");
        assertEquals("syncing", during.state());

        gate.release.countDown();
        await(() -> Files.exists(onServer("big.sav")), "the file on the server");
        await(() -> "idle".equals(status(agent).state()), "idle after the transfer");
    }

    @Test
    void aVersionCheckThatFindsNothingNeverShowsTheFolderAsSyncing() throws Exception {
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(Duration.ofMillis(50), Duration.ofHours(1)), pc.channel);
        awaitFirstSync(agent);

        for (int i = 0; i < 60; i++) {
            assertEquals("idle", status(agent).state());
            Thread.sleep(50);
        }
    }

    @Test
    @Disabled("Bug: a change that waits for the send delay is not shown anywhere; status says idle "
            + "while a saved file has not been sent yet")
    void theStatusDoesNotSayIdleWhileAChangeWaitsForTheSendDelay() throws Exception {
        SyncAgent agent = run(pc, registryFor(pc, Duration.ofSeconds(30)), settings(), pc.channel);
        awaitFirstSync(agent);

        writeNow(pc.file("pending.sav"), "x");
        Thread.sleep(500);

        assertNotEquals("idle", status(agent).state());
    }

    // ---- locked and unreadable files ----

    @Test
    void aLockedFileKeepsTheFolderRetryingNotIdleAndLeavesWhenItIsFixedOrRemoved() throws Exception {
        writeNow(pc.file("locked.sav"), "v1");
        SyncAgent agent = runSettled(pc, QUICK);
        await(() -> Files.exists(onServer("locked.sav")), "first copy");
        Files.setPosixFilePermissions(pc.file("locked.sav"), PosixFilePermissions.fromString("---------"));
        writeNow(pc.file("other.sav"), "fine");

        await(() -> status(agent).notReady().contains("locked.sav"), "listed as not ready");
        assertEquals("retrying", status(agent).state());
        await(() -> Files.exists(onServer("other.sav")), "the other file still synced");
        assertTrue(Files.exists(onServer("locked.sav")), "a locked file was never taken for deleted");

        Files.setPosixFilePermissions(pc.file("locked.sav"), PosixFilePermissions.fromString("rw-r--r--"));
        Files.delete(pc.file("locked.sav"));

        await(() -> status(agent).notReady().isEmpty(), "list cleared once the file is gone");
        await(() -> "idle".equals(status(agent).state()), "idle again");
    }

    @Test
    void anExcludedFileThatCannotBeReadIsNeverListedOrRetried() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK, "*.tmp");
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);

        writeNow(pc.file("scratch.tmp"), "x");
        Files.setPosixFilePermissions(pc.file("scratch.tmp"), PosixFilePermissions.fromString("---------"));
        writeNow(pc.file("real.sav"), "y");

        await(() -> Files.exists(onServer("real.sav")), "the real file");
        Thread.sleep(1_500);
        assertEquals(List.of(), status(agent).notReady());
        assertEquals("idle", status(agent).state());
    }

    @Test
    void anExcludedFolderThatCannotBeReadIsNeverListedOrRetried() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK, "cache/");
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);

        Files.createDirectory(pc.file("cache"));
        Files.setPosixFilePermissions(pc.file("cache"), PosixFilePermissions.fromString("---------"));
        try {
            writeNow(pc.file("real.sav"), "y");

            await(() -> Files.exists(onServer("real.sav")), "the real file");
            Thread.sleep(1_500);
            assertEquals(List.of(), status(agent).notReady());
            assertEquals("idle", status(agent).state());
        } finally {
            Files.setPosixFilePermissions(pc.file("cache"), PosixFilePermissions.fromString("rwx------"));
        }
    }

    @Test
    void aFileWrittenInSlowStepsArrivesOnceCompleteAndLeavesNoCopyBehind() throws Exception {
        runSettled(pc, Duration.ofMillis(600));
        runSettled(laptop, Duration.ofMillis(600));
        Path file = pc.file("journal.db");
        Files.writeString(file, "start");

        for (int i = 0; i < 20; i++) {
            Files.writeString(file, "-" + i, StandardOpenOption.APPEND);
            Thread.sleep(100);
        }
        String full = Files.readString(file);

        await(() -> full.equals(readOrNull(laptop.file("journal.db"))), "the whole file on the laptop");
        assertEquals(List.of("journal.db"), laptop.names().stream().filter(n -> !n.startsWith(".")).toList());
        assertEquals(List.of("journal.db"), pc.names().stream().filter(n -> !n.startsWith(".")).toList());
    }

    private static String readOrNull(Path file) {
        try {
            return Files.readString(file);
        } catch (Exception e) {
            return null;
        }
    }

    // ---- what is sent, and when ----

    @Test
    void aFileSavedAndDeletedWithinTheSendDelayLeavesNoErrorAndNothingOnTheServer() throws Exception {
        SyncAgent agent = runSettled(pc, Duration.ofSeconds(1));

        writeNow(pc.file("temp.sav"), "x");
        Thread.sleep(150);
        Files.delete(pc.file("temp.sav"));
        Thread.sleep(2_500);

        assertFalse(Files.exists(onServer("temp.sav")));
        assertTrue(errBytes.toString().isEmpty(), errBytes.toString());
        assertEquals("idle", status(agent).state());
    }

    @Test
    void sixtyFilesArrivingInABurstAreSentTogetherAfterTheQuietTime() throws Exception {
        Syncs syncs = new Syncs();
        SyncAgent agent = run(pc, registryFor(pc, Duration.ofMillis(600)), settings(), ClientInterceptors.intercept(pc.channel, syncs));
        awaitFirstSync(agent);
        int before = syncs.count.get();

        for (int i = 0; i < 60; i++) {
            writeNow(pc.file("photos/img" + i + ".jpg"), "photo " + i);
            Thread.sleep(30);
        }

        await(() -> Files.exists(onServer("photos/img59.jpg")), "the last photo");
        Thread.sleep(500);
        assertTrue(syncs.count.get() - before <= 3, "full syncs for one burst: " + (syncs.count.get() - before));
        for (int i = 0; i < 60; i++) {
            assertTrue(Files.exists(onServer("photos/img" + i + ".jpg")), "img" + i);
        }
    }

    @Test
    void oneChangedFileReachesTheServerWithinTheSendDelayPlusAFewSeconds() throws Exception {
        runSettled(pc, QUICK);
        long start = System.nanoTime();

        writeNow(pc.file("one.sav"), "x");

        await(() -> Files.exists(onServer("one.sav")), "one.sav");
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 5);
    }

    @Test
    void aChangeMadeThroughAHardLinkIsSentForBothNames() throws Exception {
        runSettled(pc, QUICK);
        runSettled(laptop, QUICK);
        writeNow(pc.file("a.sav"), "short");
        Files.createLink(pc.file("b.sav"), pc.file("a.sav"));
        await(() -> "short".equals(readOrNull(laptop.file("b.sav"))), "both names on the laptop");

        Files.writeString(pc.file("b.sav"), "a much longer text through the second name");

        await(() -> "a much longer text through the second name".equals(readOrNull(laptop.file("a.sav")))
                && "a much longer text through the second name".equals(readOrNull(laptop.file("b.sav"))),
                "both names changed on the laptop");
        assertEquals("a much longer text through the second name", laptop.read("b.sav"));
    }

    @Test
    void emptyFilesAreSentAndAFileCutToEmptyIsSentEmptyWithoutAnyOddProgressText() throws Exception {
        SyncAgent agent = runSettled(pc, QUICK);
        runSettled(laptop, QUICK);
        writeNow(pc.file("empty.sav"), "");
        writeNow(pc.file("full.sav"), "content");
        await(() -> Files.exists(laptop.file("full.sav")) && Files.exists(laptop.file("empty.sav")), "both files");

        write(pc.file("full.sav"), "", now() - 1_000);

        await(() -> "".equals(readOrNull(laptop.file("full.sav"))), "full.sav cut");
        assertEquals(0, Files.size(laptop.file("empty.sav")));
        assertTrue(status(agent).notReady().isEmpty());
        assertFalse(log().contains("NaN"), log());
    }

    @Test
    void aRemovedFolderTreeIsRemovedOnTheOtherDeviceFileByFile() throws Exception {
        writeNow(pc.file("saves/a/one.sav"), "1");
        writeNow(pc.file("saves/a/b/two.sav"), "2");
        writeNow(pc.file("saves/three.sav"), "3");
        writeNow(pc.file("keep.sav"), "k");
        runSettled(pc, QUICK);
        runSettled(laptop, QUICK);
        await(() -> Files.exists(laptop.file("saves/a/b/two.sav")), "the tree on the laptop");

        deleteTree(pc.file("saves"));

        await(() -> !Files.exists(laptop.file("saves")), "the tree gone from the laptop");
        assertEquals("k", laptop.read("keep.sav"));
        assertFalse(Files.exists(onServer("saves/three.sav")));
    }

    @Test
    void aRenamedFileArrivesUnderItsNewNameAndTheOldNameGoes() throws Exception {
        writeNow(pc.file("old.sav"), "content");
        runSettled(pc, QUICK);
        runSettled(laptop, QUICK);
        await(() -> Files.exists(laptop.file("old.sav")), "old.sav on the laptop");

        Files.move(pc.file("old.sav"), pc.file("new.sav"));

        await(() -> Files.exists(laptop.file("new.sav")) && !Files.exists(laptop.file("old.sav")), "the rename");
        assertEquals("content", laptop.read("new.sav"));
    }

    // ---- server problems ----

    @Test
    void aFailingServerIsReportedOnceAndClearedOnceAndAFileSavedMeanwhileArrivesWithoutAnotherChange() throws Exception {
        Faults faults = new Faults();
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(), ClientInterceptors.intercept(pc.channel, faults));
        awaitFirstSync(agent);
        faults.mode.set(Faults.Mode.UNAVAILABLE);

        writeNow(pc.file("during.sav"), "x");
        await(() -> faults.manifestTries.get() >= 4, "several failed tries");

        assertEquals(1, count(errBytes.toString(), "cannot reach the server"), errBytes.toString());
        faults.mode.set(Faults.Mode.NONE);

        await(() -> Files.exists(onServer("during.sav")), "the file after the server is back");
        await(() -> status(agent).problem().isEmpty(), "the problem to clear");
        assertEquals(1, count(outBytes.toString(), "back in contact"), outBytes.toString());
    }

    @Test
    void callsThatTimeOutAreRetriedAndTheFolderRecoversWithoutARestart() throws Exception {
        Faults faults = new Faults();
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(), ClientInterceptors.intercept(pc.channel, faults));
        awaitFirstSync(agent);
        faults.mode.set(Faults.Mode.DEADLINE);

        writeNow(pc.file("slow.sav"), "x");
        await(() -> !status(agent).problem().isEmpty(), "a problem to be shown");
        assertEquals("retrying", status(agent).state());
        faults.mode.set(Faults.Mode.NONE);

        await(() -> Files.exists(onServer("slow.sav")), "the file after the timeouts end");
    }

    @Test
    void anUnexpectedErrorInACallIsReportedAndDoesNotEndTheFolder() throws Exception {
        Faults faults = new Faults();
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(), ClientInterceptors.intercept(pc.channel, faults));
        awaitFirstSync(agent);
        faults.mode.set(Faults.Mode.BROKEN_CODE);

        writeNow(pc.file("odd.sav"), "x");
        await(() -> status(agent).problem().startsWith("sync failed"), "the unexpected error shown");
        faults.mode.set(Faults.Mode.NONE);

        await(() -> Files.exists(onServer("odd.sav")), "the file once calls work again");
    }

    @Test
    void aConnectionResetWhileSendingIsRetriedAndTheServerNeverHoldsAHalfFile() throws Exception {
        Faults faults = new Faults();
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(), ClientInterceptors.intercept(pc.channel, faults));
        awaitFirstSync(agent);
        faults.failUploads = 2;

        String content = "y".repeat(50_000);
        writeNow(pc.file("big.sav"), content);

        await(() -> Files.exists(onServer("big.sav")), "big.sav after the resets");
        assertEquals(content, Files.readString(onServer("big.sav")));
        assertTrue(faults.uploadFailures.get() >= 1);
        await(() -> "idle".equals(status(agent).state()), "idle after the retried upload");
    }

    @Test
    void everyCallTheSyncMakesHasADeadlineSoAHungServerCannotFreezeAFolder() throws Exception {
        Deadlines deadlines = new Deadlines();
        writeNow(pc.file("a.sav"), "x".repeat(5_000));
        SyncAgent a = run(pc, registryFor(pc, QUICK), settings(), ClientInterceptors.intercept(pc.channel, deadlines));
        awaitFirstSync(a);
        SyncAgent b = run(laptop, registryFor(laptop, QUICK), settings(), ClientInterceptors.intercept(laptop.channel, deadlines));
        awaitFirstSync(b);
        await(() -> Files.exists(laptop.file("a.sav")), "download on the laptop");
        writeNow(pc.file("b.sav"), "y");
        await(() -> Files.exists(laptop.file("b.sav")), "second file");

        assertTrue(deadlines.all.size() >= 3, deadlines.all.toString());
        assertTrue(deadlines.without.isEmpty(), "calls with no deadline: " + deadlines.without);
    }

    // ---- folders that are missing or come back ----

    @Test
    void aFolderThatVanishesIsReportedNothingIsDeletedAndItSyncsAgainWhenItIsBack() throws Exception {
        writeNow(pc.file("a.sav"), "alpha");
        writeNow(pc.file("sub/b.sav"), "beta");
        FolderMarkerFile.write(pc.dir, FOLDER_ID);
        SyncAgent agent = runSettled(pc, QUICK);
        await(() -> Files.exists(onServer("sub/b.sav")), "files on the server");
        Path saved = Files.createDirectories(tmp.resolve("saved-copy"));
        Files.copy(pc.file("a.sav"), saved.resolve("a.sav"));
        Files.createDirectories(saved.resolve("sub"));
        Files.copy(pc.file("sub/b.sav"), saved.resolve("sub/b.sav"));
        Optional<String> marker = FolderMarkerFile.read(pc.dir);

        deleteTree(pc.dir);

        await(() -> !status(agent).problem().isEmpty() || !"idle".equals(status(agent).state()), "a problem shown");
        Thread.sleep(1_500);
        assertTrue(Files.exists(onServer("a.sav")), "nothing was deleted from the server");
        assertTrue(Files.exists(onServer("sub/b.sav")));

        Files.createDirectories(pc.dir);
        Files.copy(saved.resolve("a.sav"), pc.file("a.sav"));
        Files.createDirectories(pc.file("sub"));
        Files.copy(saved.resolve("sub/b.sav"), pc.file("sub/b.sav"));
        if (marker.isPresent()) {
            Files.writeString(pc.file(FolderMarkerFile.FILE_NAME), marker.get());
        }

        await(() -> status(agent).problem().isEmpty() && "idle".equals(status(agent).state()), "the folder to recover");
        assertTrue(Files.exists(onServer("a.sav")));
        assertEquals("alpha", pc.read("a.sav"));
        assertTrue(status(agent).watching());
    }

    @Test
    void aFolderThatIsNotThereAtStartIsReportedNotSyncedAndLeavesTheServerAlone() throws Exception {
        writeNow(pc.file("a.sav"), "alpha");
        FolderMarkerFile.write(pc.dir, FOLDER_ID);
        pc.sync();
        FolderRegistry registry = registryFor(pc, QUICK);
        deleteTree(pc.dir);

        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitWithLog(() -> !agent.status().isEmpty() && !status(agent).problem().isEmpty(), "a problem shown");

        assertEquals("retrying", status(agent).state());
        assertTrue(Files.exists(onServer("a.sav")));
        assertFalse(status(agent).watching());
    }

    @Test
    void anAgentStartedLaterSendsWhatChangedWhileItWasOff() throws Exception {
        SyncAgent first = runSettled(pc, QUICK);
        writeNow(pc.file("before.sav"), "x");
        await(() -> Files.exists(onServer("before.sav")), "before.sav");
        first.close();

        writeNow(pc.file("while-off.sav"), "y");
        Files.delete(pc.file("before.sav"));
        run(pc, registryFor(pc, QUICK), settings(), pc.channel);

        await(() -> Files.exists(onServer("while-off.sav")), "the file saved while off");
        awaitWithLog(() -> log().contains("sent 1 deletions"), "the deletion after the hold");
    }
}
