package ro.deiutzentertainment.nodefilesync.core.control;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.core.manifest.ManifestBuilder;
import ro.deiutzentertainment.nodefilesync.proto.TControlResponse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SyncthingLessonsControlTest {

    @TempDir
    Path tmp;

    @Test
    void controlCommandAnswersWhileAScanRunsOnAnotherThread() throws Exception {
        Path share = Files.createDirectories(tmp.resolve("share"));
        for (int i = 0; i < 3000; i++) {
            Files.writeString(share.resolve("f" + i), "v" + i);
        }
        Path socket = tmp.resolve("c.sock");
        CountDownLatch scanDone = new CountDownLatch(1);
        try (ControlServer server = ControlServer.start(socket,
                args -> TControlResponse.newBuilder().setStdout("ok").build())) {
            Thread scan = new Thread(() -> {
                new ManifestBuilder(share).build();
                scanDone.countDown();
            });
            scan.start();
            var reply = assertTimeoutPreemptively(Duration.ofSeconds(30), () -> ControlClient.send(socket, List.of("status")));
            assertEquals("ok", reply.orElseThrow().getStdout());
            assertTrue(scanDone.await(60, TimeUnit.SECONDS));
        }
    }

    @Test
    void closingTheServerStopsItPromptlyAndRemovesTheSocket() throws Exception {
        Path socket = tmp.resolve("c.sock");
        ControlServer server = ControlServer.start(socket, args -> TControlResponse.newBuilder().build());
        assertTrue(ControlClient.answers(socket));

        assertTimeoutPreemptively(Duration.ofSeconds(10), server::close);

        assertFalse(Files.exists(socket));
        assertFalse(ControlClient.answers(socket));
    }
}
