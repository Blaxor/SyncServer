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
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.cli.agent.SyncAgent;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateDirectory;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.folder.InMemoryFolderRegistry;
import ro.deiutzentertainment.nodefilesync.proto.SyncServiceGrpc;
import ro.deiutzentertainment.nodefilesync.proto.TGetManifestRequest;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The sync agent on real folders and a real server: changes travel without a command. */
class AgentSyncTest extends SyncDevicesTestBase {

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

    private String log() {
        return outBytes + "\n" + errBytes;
    }

    private static AgentSettings settings(Duration hold) {
        return new AgentSettings(Duration.ofMillis(500), Duration.ofHours(1), Duration.ofMinutes(5), hold,
                Duration.ofMillis(100));
    }

    private static AgentSettings settings() {
        return settings(Duration.ofSeconds(1));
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

    private SyncAgent run(Device d, Duration sendDelay) throws Exception {
        SyncAgent agent = run(d, registryFor(d, sendDelay), settings(), d.channel);
        awaitFirstSync(agent);
        return agent;
    }

    private static Optional<FolderStatus> status(SyncAgent agent) {
        return agent.status().stream().findFirst();
    }

    private static void awaitFirstSync(SyncAgent agent) throws Exception {
        await(() -> status(agent).map(s -> s.lastSync() != null && s.watching()).orElse(false), "first sync");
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

    private void writeNow(Path file, String text) throws Exception {
        write(file, text, now() - 5_000);
    }

    /** Removes the device names from every manifest answer, as a server that does not send them would. */
    private static final class WithoutDeviceNames implements ClientInterceptor {
        @Override
        public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                     Channel next) {
            return new ForwardingClientCall.SimpleForwardingClientCall<>(next.newCall(method, options)) {
                @Override
                public void start(Listener<R> listener, Metadata headers) {
                    super.start(new io.grpc.ForwardingClientCallListener.SimpleForwardingClientCallListener<>(listener) {
                        @Override
                        @SuppressWarnings("unchecked")
                        public void onMessage(R message) {
                            if (message instanceof ro.deiutzentertainment.nodefilesync.proto.TGetManifestResponse m) {
                                message = (R) m.toBuilder().clearDeviceNames().build();
                            }
                            super.onMessage(message);
                        }
                    }, headers);
                }
            };
        }
    }

    /** Counts the full manifest requests, one for each sync. */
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

    /** Fails every call as an unreachable server would, while switched on, and counts the full manifest requests. */
    private static final class Outage implements ClientInterceptor {
        final AtomicBoolean down = new AtomicBoolean();
        final AtomicInteger attempts = new AtomicInteger();

        @Override
        public <Q, R> ClientCall<Q, R> interceptCall(MethodDescriptor<Q, R> method, CallOptions options,
                                                     Channel next) {
            if (!down.get()) {
                return next.newCall(method, options);
            }
            if (method.equals(SyncServiceGrpc.getGetManifestMethod())) {
                attempts.incrementAndGet();
            }
            return new ClientCall<>() {
                @Override
                public void start(Listener<R> listener, Metadata headers) {
                    listener.onClose(Status.UNAVAILABLE.withDescription("connection refused"), new Metadata());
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

    @Test
    void aChangeOnOneDeviceReachesTheOtherWithoutACommand() throws Exception {
        run(pc, QUICK);
        run(laptop, QUICK);

        writeNow(pc.file("slot1.sav"), "game state");

        await(() -> Files.exists(laptop.file("slot1.sav")), "slot1.sav on the laptop");
        assertEquals("game state", laptop.read("slot1.sav"));
    }

    @Test
    void anEditOnTheSecondDeviceComesBackToTheFirst() throws Exception {
        run(pc, QUICK);
        run(laptop, QUICK);
        writeNow(pc.file("slot1.sav"), "first");
        await(() -> Files.exists(laptop.file("slot1.sav")), "first copy");

        write(laptop.file("slot1.sav"), "second, longer", now());

        await(() -> "second, longer".equals(readOrNull(pc.file("slot1.sav"))), "edit back on the pc");
    }

    private static String readOrNull(Path file) {
        try {
            return Files.readString(file);
        } catch (Exception e) {
            return null;
        }
    }

    @Test
    void aChangedFileIsNotSentBeforeTheSendDelayHasPassed() throws Exception {
        run(pc, Duration.ofSeconds(3));

        writeNow(pc.file("a.txt"), "x");
        Thread.sleep(1200);
        assertFalse(Files.exists(onServer("a.txt")), "sent before the send delay");

        await(() -> Files.exists(onServer("a.txt")), "a.txt on the server");
    }

    @Test
    void aFileThatKeepsChangingIsNotSentUntilItStops() throws Exception {
        run(pc, Duration.ofMillis(1500));
        long end = System.nanoTime() + 3_500_000_000L;
        int n = 0;
        while (System.nanoTime() < end) {
            write(pc.file("big.sav"), "version " + n++, now());
            Thread.sleep(400);
            assertFalse(Files.exists(onServer("big.sav")), "sent while the file was still changing");
        }
        String last = "version " + (n - 1);

        await(() -> last.equals(readOrNull(onServer("big.sav"))), "the last version on the server");
    }

    @Test
    void filesInASubfolderCreatedWhileRunningAreSent() throws Exception {
        run(pc, QUICK);

        writeNow(pc.file("new/deeper/slot.sav"), "deep");

        await(() -> Files.exists(onServer("new/deeper/slot.sav")), "new/deeper/slot.sav on the server");
        assertEquals("deep", Files.readString(onServer("new/deeper/slot.sav")));
    }

    @Test
    void aFolderCopiedInWithManyFilesIsSentWhole() throws Exception {
        run(pc, QUICK);

        for (int i = 0; i < 25; i++) {
            writeNow(pc.file("copy/inner/part" + i + ".dat"), "data " + i);
        }

        await(() -> {
            for (int i = 0; i < 25; i++) {
                if (!Files.exists(onServer("copy/inner/part" + i + ".dat"))) {
                    return false;
                }
            }
            return true;
        }, "25 files on the server");
    }

    @Test
    void filesTheAgentReceivesAreNotTakenForChangesAndNotSyncedAgain() throws Exception {
        Syncs syncs = new Syncs();
        run(pc, QUICK);
        SyncAgent receiver = run(laptop, registryFor(laptop, QUICK), settings(),
                ClientInterceptors.intercept(laptop.channel, syncs));
        awaitFirstSync(receiver);

        writeNow(pc.file("new/slot.sav"), "from the pc");
        await(() -> Files.exists(laptop.file("new/slot.sav")), "file on the laptop");
        Thread.sleep(1500);
        int settled = syncs.count.get();
        Thread.sleep(2500);

        assertEquals(settled, syncs.count.get(), "the agent synced again after its own writes");
    }

    @Test
    void aFileTheAgentRemovedBecauseAnotherDeviceDeletedItIsNotTakenForAChange() throws Exception {
        Syncs syncs = new Syncs();
        run(pc, QUICK);
        SyncAgent receiver = run(laptop, registryFor(laptop, QUICK), settings(),
                ClientInterceptors.intercept(laptop.channel, syncs));
        awaitFirstSync(receiver);
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(laptop.file("old.sav")), "file on the laptop");

        Files.delete(pc.file("old.sav"));
        await(() -> !Files.exists(laptop.file("old.sav")), "file removed on the laptop");
        Thread.sleep(1500);
        int settled = syncs.count.get();
        Thread.sleep(2500);

        assertEquals(settled, syncs.count.get(), "the agent synced again after its own removal");
    }

    @Test
    void aChangeToAnExcludedFileDoesNotStartASync() throws Exception {
        Syncs syncs = new Syncs();
        FolderRegistry registry = registryFor(pc, QUICK, "*.tmp");
        SyncAgent agent = run(pc, registry, settings(), ClientInterceptors.intercept(pc.channel, syncs));
        awaitFirstSync(agent);
        int before = syncs.count.get();

        writeNow(pc.file("scratch.tmp"), "x");
        Thread.sleep(2000);

        assertEquals(before, syncs.count.get());
        assertFalse(Files.exists(onServer("scratch.tmp")));
    }

    @Test
    void aDeletionIsSentAfterTheHoldAndRemovedOnTheOtherDevice() throws Exception {
        run(pc, QUICK);
        run(laptop, QUICK);
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(laptop.file("old.sav")), "file on the laptop");

        Files.delete(pc.file("old.sav"));
        Thread.sleep(700);
        assertTrue(Files.exists(onServer("old.sav")), "deleted before the hold ended");

        await(() -> !Files.exists(onServer("old.sav")), "file gone from the server");
        await(() -> !Files.exists(laptop.file("old.sav")), "file gone from the laptop");
        assertTrue(log().contains("holding 1 deletions"), log());
    }

    @Test
    void theLogNamesWhatWasDeletedAndByWhichDevice() throws Exception {
        run(pc, QUICK);
        run(laptop, QUICK);
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(laptop.file("old.sav")), "file on the laptop");

        Files.delete(pc.file("old.sav"));
        await(() -> !Files.exists(laptop.file("old.sav")), "file gone from the laptop");

        assertTrue(log().contains("Docs: deleted old.sav (by this device)"), log());
        assertTrue(log().contains("Docs: deleted old.sav (by device pc)"), log());
        assertFalse(log().contains(pc.credentials.getDeviceId()), log());
    }

    @Test
    void theLogTellsThatLeftoverDownloadsWereRemoved() throws Exception {
        Path left = new StateDirectory(pc.state).folderDir(FOLDER_ID).resolve("tmp/files/old/chunk-ab");
        write(left, "12345", now());

        run(pc, QUICK);

        assertFalse(Files.exists(left));
        assertTrue(log().contains("Docs: removed 1 leftover download files (5 B)"), log());
    }

    @Test
    void theServerAnswerNamesTheDevicesThatDeleted() throws Exception {
        run(pc, QUICK);
        SyncAgent laptopAgent = run(laptop, QUICK);
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(laptop.file("old.sav")), "file on the laptop");
        laptopAgent.close();
        Files.delete(pc.file("old.sav"));
        await(() -> !Files.exists(onServer("old.sav")), "file gone from the server");

        assertEquals(java.util.Map.of(pc.credentials.getDeviceId(), "pc"),
                laptop.sync.manifest(FOLDER_ID).getDeviceNamesMap());
    }

    @Test
    void theLogShowsTheIdWhenTheServerGaveNoName() throws Exception {
        run(pc, QUICK);
        run(laptop, registryFor(laptop, QUICK), settings(), ClientInterceptors.intercept(laptop.channel,
                new WithoutDeviceNames()));
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(laptop.file("old.sav")), "file on the laptop");

        Files.delete(pc.file("old.sav"));
        await(() -> !Files.exists(laptop.file("old.sav")), "file gone from the laptop");

        assertTrue(log().contains("Docs: deleted old.sav (by device " + pc.credentials.getDeviceId() + ")"), log());
    }

    @Test
    void aChangeWaitingOutTheSendDelayShowsAsChanging() throws Exception {
        SyncAgent agent = run(pc, Duration.ofSeconds(3));

        writeNow(pc.file("a.sav"), "x");

        await(() -> status(agent).orElseThrow().state().equals("changing"), "state changing");
        await(() -> Files.exists(onServer("a.sav")), "a.sav on the server");
        await(() -> status(agent).orElseThrow().state().equals("idle"), "state idle again");
    }

    @Test
    void anEditIsSentWhileADeletionIsHeld() throws Exception {
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(Duration.ofSeconds(4)), pc.channel);
        awaitFirstSync(agent);
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(onServer("old.sav")), "file on the server");

        Files.delete(pc.file("old.sav"));
        await(() -> log().contains("holding 1 deletions"), "the hold to start");
        writeNow(pc.file("fresh.sav"), "new");

        assertTrue(Files.exists(onServer("old.sav")));
        await(() -> log().contains("sent 1 deletions"), "deletion sent after the hold");
        assertEquals("new", readOrNull(onServer("fresh.sav")));
    }

    @Test
    void aChangeMadeByAnotherDeviceIsPickedUpByTheVersionCheck() throws Exception {
        run(laptop, QUICK);
        writeNow(pc.file("remote.sav"), "from elsewhere");
        pc.sync();

        await(() -> Files.exists(laptop.file("remote.sav")), "file on the laptop through the version check");
    }

    @Test
    void changesMadeWhileNoAgentRanAreSentWhenItStarts() throws Exception {
        writeNow(pc.file("offline.sav"), "made while off");

        run(pc, QUICK);

        assertEquals("made while off", Files.readString(onServer("offline.sav")));
    }

    @Test
    void aFolderAddedWhileTheAgentRunsStartsSyncing() throws Exception {
        FolderRegistry registry = new InMemoryFolderRegistry();
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        Thread.sleep(300);
        assertTrue(agent.status().isEmpty());

        registry.add(new FolderRecord(FOLDER_ID, "Docs", pc.dir, List.of(), true, QUICK));
        writeNow(pc.file("late.sav"), "x");

        await(() -> Files.exists(onServer("late.sav")), "file of the added folder on the server");
    }

    @Test
    void aPausedFolderIsNotSyncedAndResumeCatchesUp() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);
        FolderRecord record = registry.findById(FOLDER_ID).orElseThrow();

        registry.update(record.withEnabled(false));
        await(() -> agent.status().isEmpty(), "the folder to stop");
        writeNow(pc.file("while-paused.sav"), "x");
        Thread.sleep(1500);
        assertFalse(Files.exists(onServer("while-paused.sav")));

        registry.update(record.withEnabled(true));

        await(() -> Files.exists(onServer("while-paused.sav")), "the file after resume");
    }

    @Test
    void aNewSendDelayAppliesToTheRunningFolder() throws Exception {
        FolderRegistry registry = registryFor(pc, Duration.ofSeconds(30));
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);
        writeNow(pc.file("slow.sav"), "x");
        Thread.sleep(800);
        assertFalse(Files.exists(onServer("slow.sav")));

        registry.update(registry.findById(FOLDER_ID).orElseThrow().withSendDelay(Duration.ofMillis(200)));

        await(() -> Files.exists(onServer("slow.sav")), "the file with the shorter delay");
    }

    @Test
    void newExcludesApplyToTheRunningFolderAtOnce() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);

        registry.update(registry.findById(FOLDER_ID).orElseThrow().withExcludes(List.of("*.tmp")));
        Thread.sleep(300);
        writeNow(pc.file("a.tmp"), "x");
        writeNow(pc.file("b.sav"), "y");

        await(() -> Files.exists(onServer("b.sav")), "b.sav on the server");
        assertFalse(Files.exists(onServer("a.tmp")));
    }

    @Test
    void anUnreachableServerIsRetriedWithGrowingWaitsAndReportedOnce() throws Exception {
        Outage outage = new Outage();
        SyncAgent agent = run(pc, registryFor(pc, QUICK), settings(), ClientInterceptors.intercept(pc.channel, outage));
        awaitFirstSync(agent);
        outage.down.set(true);

        writeNow(pc.file("a.txt"), "x");
        Thread.sleep(3000);

        int attempts = outage.attempts.get();
        assertTrue(attempts >= 2 && attempts <= 6, "attempts while down: " + attempts);
        assertEquals(1, count(errBytes.toString(), "cannot reach the server"), errBytes.toString());
        assertEquals("retrying", status(agent).orElseThrow().state());
        assertFalse(status(agent).orElseThrow().problem().isEmpty());

        outage.down.set(false);

        await(() -> Files.exists(onServer("a.txt")), "a.txt after the server is back");
        await(() -> status(agent).orElseThrow().problem().isEmpty(), "the problem to clear");
        assertTrue(outBytes.toString().contains("back in contact"), outBytes.toString());
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) {
            n++;
        }
        return n;
    }

    @Test
    void anUnreadableFileIsNotReadyNeverDeletedAndSentOnceItCanBeRead() throws Exception {
        assertTrue(!"root".equals(System.getProperty("user.name")), "needs a user that file permissions apply to");
        run(pc, QUICK);
        writeNow(pc.file("locked.sav"), "v1");
        await(() -> Files.exists(onServer("locked.sav")), "locked.sav on the server");
        SyncAgent agent = agents.get(0);

        Files.setLastModifiedTime(pc.file("locked.sav"), java.nio.file.attribute.FileTime.fromMillis(now() + 5_000));
        Files.setPosixFilePermissions(pc.file("locked.sav"), PosixFilePermissions.fromString("---------"));
        writeNow(pc.file("other.sav"), "x");
        await(() -> Files.exists(onServer("other.sav")), "the next file sent meanwhile");
        await(() -> status(agent).orElseThrow().notReady().contains("locked.sav"), "locked.sav listed as not ready");

        assertTrue(Files.exists(pc.file("locked.sav")));
        assertTrue(Files.exists(onServer("locked.sav")));
        assertEquals("v1", Files.readString(onServer("locked.sav")));

        Files.setPosixFilePermissions(pc.file("locked.sav"), PosixFilePermissions.fromString("rw-r--r--"));
        write(pc.file("locked.sav"), "v2 now readable", now());

        await(() -> "v2 now readable".equals(readOrNull(onServer("locked.sav"))), "locked.sav sent once readable");
        await(() -> status(agent).orElseThrow().notReady().isEmpty(), "not ready list to clear");
    }

    @Test
    void aFileNotReadyForTheChangingTimeIsListedAsChanging() throws Exception {
        assertTrue(!"root".equals(System.getProperty("user.name")), "needs a user that file permissions apply to");
        AgentSettings quickChanging = new AgentSettings(Duration.ofMillis(500), Duration.ofHours(1),
                Duration.ofSeconds(1), Duration.ofSeconds(1), Duration.ofMillis(100));
        SyncAgent agent = run(pc, registryFor(pc, QUICK), quickChanging, pc.channel);
        awaitFirstSync(agent);

        writeNow(pc.file("held.sav"), "x");
        Files.setPosixFilePermissions(pc.file("held.sav"), PosixFilePermissions.fromString("---------"));

        await(() -> status(agent).orElseThrow().changing().contains("held.sav"), "held.sav listed as changing");
        await(() -> log().contains("changing: held.sav"), "the changing notice");
    }

    @Test
    void removingTheFolderStopsWatchingAtOnce() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);
        FolderRecord record = registry.findById(FOLDER_ID).orElseThrow();

        FolderRemovalStateAccess.mark(pc.state, FOLDER_ID);
        registry.update(record.withEnabled(false));

        await(() -> agent.status().isEmpty(), "the folder to stop being watched");
        writeNow(pc.file("after.sav"), "x");
        Thread.sleep(1500);
        assertFalse(Files.exists(onServer("after.sav")));
    }

    @Test
    void aFolderBeingRemovedIsNotStartedByTheAgent() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        FolderRemovalStateAccess.mark(pc.state, FOLDER_ID);

        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        Thread.sleep(600);

        assertTrue(agent.status().isEmpty());
        assertFalse(Files.exists(onServer("anything")));
    }

    @Test
    void folderRemoveEndsARunningDeletionHoldInsteadOfWaitingItOut() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(Duration.ofSeconds(60)), pc.channel);
        awaitFirstSync(agent);
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(onServer("old.sav")), "file on the server");
        Files.delete(pc.file("old.sav"));
        await(() -> log().contains("holding 1 deletions"), "the hold to start");

        long start = System.nanoTime();
        FolderRemove remove = new FolderRemove(new FolderSync(pc.channel, pc.credentials, pc.state), registry,
                pc.state, out, err);
        int exit = remove.run(registry.findById(FOLDER_ID).orElseThrow(), new FolderRemove.Options(true, false, true),
                question -> true);

        assertEquals(0, exit, log());
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 15, "waited out the hold");
        await(() -> agent.status().isEmpty(), "the agent to drop the folder");
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void folderRemoveWaitsForASyncThatIsStillRunning() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        pc.sync();
        StateLock running = StateLock.acquire(new StateDirectory(pc.state).folderDir(FOLDER_ID), Duration.ZERO);
        Thread release = new Thread(() -> {
            try {
                Thread.sleep(700);
                running.close();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        release.start();
        FolderRemove remove = new FolderRemove(new FolderSync(pc.channel, pc.credentials, pc.state), registry,
                pc.state, out, err);
        remove.syncWait(Duration.ofSeconds(10));

        int exit = remove.run(registry.findById(FOLDER_ID).orElseThrow(), new FolderRemove.Options(true, false, true),
                question -> true);
        release.join();

        assertEquals(0, exit, log());
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void folderRemoveGivesUpWhenASyncStaysRunningAndFinishesOnTheNextRun() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        pc.sync();
        FolderRemove remove = new FolderRemove(new FolderSync(pc.channel, pc.credentials, pc.state), registry,
                pc.state, out, err);
        remove.syncWait(Duration.ofMillis(200));
        StateLock running = StateLock.acquire(new StateDirectory(pc.state).folderDir(FOLDER_ID), Duration.ZERO);

        int first;
        try {
            first = remove.run(registry.findById(FOLDER_ID).orElseThrow(), new FolderRemove.Options(true, false, true),
                    question -> true);
        } finally {
            running.close();
        }

        assertEquals(1, first);
        assertTrue(errBytes.toString().contains("still running"), errBytes.toString());
        assertTrue(FolderRemovalState.read(pc.state, FOLDER_ID).isPresent());
        assertFalse(registry.findById(FOLDER_ID).orElseThrow().enabled());

        int second = remove.run(registry.findById(FOLDER_ID).orElseThrow(), new FolderRemove.Options(true, false, true),
                question -> true);

        assertEquals(0, second, log());
        assertTrue(registry.findAll().isEmpty());
    }

    @Test
    void aSyncStartedAfterTheRemovalWasRecordedIsRefused() throws Exception {
        pc.sync();
        FolderRemovalStateAccess.mark(pc.state, FOLDER_ID);

        FolderSync.SyncException e = org.junit.jupiter.api.Assertions.assertThrows(FolderSync.SyncException.class,
                () -> pc.sync());

        assertTrue(e.getMessage().contains("being removed"), e.getMessage());
    }

    @Test
    void anEndedShareStopsTheFolderAndKeepsTheFiles() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(), pc.channel);
        awaitFirstSync(agent);
        writeNow(pc.file("keep.sav"), "mine");
        await(() -> Files.exists(onServer("keep.sav")), "file on the server");

        assertTrue(server.unshare(FOLDER_ID));

        await(() -> registry.findAll().isEmpty(), "the folder to be dropped");
        assertTrue(Files.exists(pc.file("keep.sav")));
        assertTrue(log().contains("ended the share"), log());
        await(() -> agent.status().isEmpty(), "the agent to forget the folder");
    }

    @Test
    void stoppingTheAgentStopsSyncing() throws Exception {
        SyncAgent agent = run(pc, QUICK);

        agent.close();
        writeNow(pc.file("after-stop.sav"), "x");
        Thread.sleep(1500);

        assertFalse(Files.exists(onServer("after-stop.sav")));
        assertTrue(agent.status().isEmpty());
    }

    @Test
    void stoppingTheAgentEndsADeletionHoldAtOnce() throws Exception {
        FolderRegistry registry = registryFor(pc, QUICK);
        SyncAgent agent = run(pc, registry, settings(Duration.ofSeconds(60)), pc.channel);
        awaitFirstSync(agent);
        writeNow(pc.file("old.sav"), "x");
        await(() -> Files.exists(onServer("old.sav")), "file on the server");
        Files.delete(pc.file("old.sav"));
        await(() -> log().contains("holding 1 deletions"), "the hold to start");

        long start = System.nanoTime();
        agent.close();

        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 8, "stopping waited out the hold");
        assertTrue(Files.exists(onServer("old.sav")));
    }

    @Test
    void theStatusShowsTheFolderAsIdleOnceItIsSynced() throws Exception {
        SyncAgent agent = run(pc, QUICK);

        FolderStatus s = status(agent).orElseThrow();

        assertEquals("Docs", s.name());
        assertNotNull(s.lastSync());
        assertTrue(s.watching());
        assertEquals("", s.problem());
        assertTrue(s.notReady().isEmpty());
    }

    @Test
    void twoDevicesEditingDifferentFilesBothEndWithBoth() throws Exception {
        run(pc, QUICK);
        run(laptop, QUICK);

        writeNow(pc.file("pc.sav"), "from pc");
        writeNow(laptop.file("laptop.sav"), "from laptop");

        await(() -> Files.exists(laptop.file("pc.sav")) && Files.exists(pc.file("laptop.sav")), "both files on both");
        assertEquals(pc.names(), laptop.names());
    }
}
