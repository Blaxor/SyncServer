package ro.deiutzentertainment.nodefilesync.core.control;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OneWriterTest {

    @TempDir
    Path state;

    @Test
    void withNoAgentTheCommandRunsDirectlyUnderTheLock() throws Exception {
        AtomicBoolean lockedDuringRun = new AtomicBoolean();
        OneWriter.Outcome outcome = OneWriter.run(state, List.of("x"), Duration.ofSeconds(1), () -> {
            lockedDuringRun.set(!lockIsFree());
            return 7;
        });
        assertEquals(new OneWriter.RanDirect(7), outcome);
        assertTrue(lockedDuringRun.get());
        assertTrue(lockIsFree(), "the lock is released afterwards");
    }

    @Test
    void withARunningAgentTheCommandGoesThroughTheChannel() throws Exception {
        AtomicBoolean ranDirect = new AtomicBoolean();
        try (StateLock agentLock = StateLock.acquire(state);
             ControlServer agent = ControlServer.start(OneWriter.socketPath(state),
                     args -> TControlResponse.newBuilder().setExitCode(0).setStdout("via agent " + args).build())) {
            OneWriter.Outcome outcome = OneWriter.run(state, List.of("token", "create"), Duration.ofSeconds(1), () -> {
                ranDirect.set(true);
                return 0;
            });
            OneWriter.Forwarded forwarded = assertInstanceOf(OneWriter.Forwarded.class, outcome);
            assertEquals("via agent [token, create]", forwarded.response().getStdout());
        }
        assertFalse(ranDirect.get());
    }

    @Test
    void aLockHeldWithoutAnAnsweringChannelFailsAndChangesNothing() throws Exception {
        AtomicBoolean ranDirect = new AtomicBoolean();
        try (StateLock stuck = StateLock.acquire(state)) {
            OneWriter.Outcome outcome = OneWriter.run(state, List.of("x"), Duration.ofMillis(300), () -> {
                ranDirect.set(true);
                return 0;
            });
            OneWriter.NotAnswering refused = assertInstanceOf(OneWriter.NotAnswering.class, outcome);
            assertTrue(refused.message().contains("nothing was changed"), refused.message());
        }
        assertFalse(ranDirect.get());
    }

    @Test
    void aBusyLockIsWaitedForAndTheCommandThenRunsDirectly() throws Exception {
        StateLock busy = StateLock.acquire(state);
        Thread releaser = Thread.ofVirtual().start(() -> {
            try {
                Thread.sleep(200);
                busy.close();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        OneWriter.Outcome outcome = OneWriter.run(state, List.of("x"), Duration.ofSeconds(5), () -> 3);
        releaser.join();
        assertEquals(new OneWriter.RanDirect(3), outcome);
    }

    @Test
    void anAgentIsSeenAsRunningOnlyWhileItsChannelAnswers() throws Exception {
        assertFalse(OneWriter.agentRunning(state));
        try (ControlServer agent = ControlServer.start(OneWriter.socketPath(state),
                args -> TControlResponse.getDefaultInstance())) {
            assertTrue(OneWriter.agentRunning(state));
        }
        assertFalse(OneWriter.agentRunning(state));
    }

    private boolean lockIsFree() {
        try (StateLock probe = StateLock.acquire(state, Duration.ZERO)) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
