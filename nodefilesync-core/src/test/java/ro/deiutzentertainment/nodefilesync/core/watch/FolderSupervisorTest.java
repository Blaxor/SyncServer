package ro.deiutzentertainment.nodefilesync.core.watch;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class FolderSupervisorTest {

    private static final Duration LONG = Duration.ofHours(1);
    private static final PrintStream QUIET = new PrintStream(new ByteArrayOutputStream(), true);

    private final FolderSupervisor<Worker> supervisor = new FolderSupervisor<>("supervisor", LONG, s -> { });

    /** A worker that looks, while it is being stopped, at what another thread sees in the list of running workers. */
    private final class Worker extends WatchedFolderWorker {

        private boolean goneBeforeStopped;

        Worker() {
            super("worker", new FolderSchedule(LONG, LONG, LONG, Instant.now()), new WatchKeeper("Docs", QUIET, QUIET));
        }

        @Override
        public void stop() {
            try {
                goneBeforeStopped = CompletableFuture.supplyAsync(supervisor::running)
                        .get(300, TimeUnit.MILLISECONDS).isEmpty();
            } catch (TimeoutException stillWaiting) {
                goneBeforeStopped = false;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            super.stop();
        }

        @Override
        protected void check() {
        }

        @Override
        protected void sync() {
        }
    }

    @Test
    void aFolderLeavesTheListOnlyAfterItsWorkerStopped() {
        Worker worker = new Worker();
        supervisor.add("folder", worker);

        supervisor.retainOnly(Set.of());

        assertFalse(worker.goneBeforeStopped);
        assertEquals(List.of(), supervisor.running());
    }
}
