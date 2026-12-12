package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ro.deiutzentertainment.nodefilesync.cli.ClientStateRoot;
import ro.deiutzentertainment.nodefilesync.cli.agent.RunCommand;
import ro.deiutzentertainment.nodefilesync.core.datastorage.StateLock;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code folder delay}, {@code folder pause}, {@code folder resume} and the {@code run} refusals. */
class FolderRunSettingsCommandTest {

    @TempDir
    Path tmp;

    private FolderRegistry registry;

    @BeforeEach
    void setUp() {
        registry = CliTestSupport.registry(tmp);
        assertEquals(0, CliTestSupport.run("folder", "add", tmp.resolve("saves").toString(), "--name", "saves")
                .exitCode());
    }

    @AfterEach
    void tearDown() {
        FolderRegistryLocator.setOverrideForTesting(null);
        ClientStateRoot.setForTesting(null);
    }

    private FolderRecord saves() {
        return FolderLookup.byName(registry, "saves").orElseThrow();
    }

    @Test
    void delaySetsTheSendDelayInSeconds() {
        CliTestSupport.Result r = CliTestSupport.run("folder", "delay", "saves", "12");

        assertEquals(0, r.exitCode(), r.stderr());
        assertEquals(Duration.ofSeconds(12), saves().sendDelay());
        assertTrue(r.stdout().contains("12 seconds"), r.stdout());
    }

    @Test
    void delayRefusesZeroNegativeTextAndTooLongValues() {
        for (String bad : new String[] {"0", "-3", "soon", "3601", "99999999999999999999", "2.5"}) {
            CliTestSupport.Result r = CliTestSupport.run("folder", "delay", "saves", bad);

            assertEquals(1, r.exitCode(), bad);
            assertTrue(r.stderr().contains("from 1 to 3600"), r.stderr());
        }
        assertEquals(FolderRecord.DEFAULT_SEND_DELAY, saves().sendDelay());
    }

    @Test
    void delayRefusesAnUnknownFolder() {
        CliTestSupport.Result r = CliTestSupport.run("folder", "delay", "nope", "5");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("no folder named 'nope'"), r.stderr());
    }

    @Test
    void delayKeepsTheExcludesAndTheEnabledState() {
        CliTestSupport.run("folder", "exclude", "saves", "add", "*.tmp");
        CliTestSupport.run("folder", "pause", "saves");

        CliTestSupport.run("folder", "delay", "saves", "9");

        assertEquals(java.util.List.of("*.tmp"), saves().excludes());
        assertFalse(saves().enabled());
    }

    @Test
    void pauseStopsTheFolderAndListShowsItPaused() {
        CliTestSupport.Result r = CliTestSupport.run("folder", "pause", "saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertFalse(saves().enabled());
        assertTrue(CliTestSupport.run("folder", "list").stdout().contains("paused"));
    }

    @Test
    void pausingAPausedFolderSaysSoAndChangesNothing() {
        CliTestSupport.run("folder", "pause", "saves");

        CliTestSupport.Result r = CliTestSupport.run("folder", "pause", "saves");

        assertEquals(0, r.exitCode());
        assertTrue(r.stdout().contains("already paused"), r.stdout());
    }

    @Test
    void resumeSyncsTheFolderAgain() {
        CliTestSupport.run("folder", "pause", "saves");

        CliTestSupport.Result r = CliTestSupport.run("folder", "resume", "saves");

        assertEquals(0, r.exitCode(), r.stderr());
        assertTrue(saves().enabled());
    }

    @Test
    void resumingAFolderThatIsNotPausedSaysSo() {
        CliTestSupport.Result r = CliTestSupport.run("folder", "resume", "saves");

        assertEquals(0, r.exitCode());
        assertTrue(r.stdout().contains("not paused"), r.stdout());
    }

    @Test
    void pauseAndResumeRefuseAnUnknownFolder() {
        assertEquals(1, CliTestSupport.run("folder", "pause", "nope").exitCode());
        assertEquals(1, CliTestSupport.run("folder", "resume", "nope").exitCode());
    }

    @Test
    void aFolderBeingRemovedCannotBeResumed() throws Exception {
        FolderRecord saves = saves();
        Path removal = Files.createDirectories(tmp.resolve("client-state/folders/" + saves.id()));
        Files.write(removal.resolve("removal.pb"), new byte[0]);
        registry.update(saves.withEnabled(false));

        CliTestSupport.Result r = CliTestSupport.run("folder", "resume", "saves");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("being removed"), r.stderr());
        assertFalse(saves().enabled());
    }

    @Test
    void runRefusesADeviceThatIsNotEnrolled() {
        CliTestSupport.Result r = CliTestSupport.run("run");

        assertEquals(1, r.exitCode());
        assertTrue(r.stderr().contains("not enrolled"), r.stderr());
    }

    @Test
    void runRefusesWhileAnotherProcessHoldsTheStateFolder() throws Exception {
        Path state = ClientStateRoot.get();
        ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile.write(
                state.resolve(ro.deiutzentertainment.nodefilesync.core.device.DeviceCredentialsFile.FILE_NAME),
                ro.deiutzentertainment.nodefilesync.proto.TDeviceCredentials.newBuilder()
                        .setServerAddress("127.0.0.1:1").setDeviceId("d").setDeviceSecret("s").build());
        RunCommand.setLockWaitForTesting(Duration.ofMillis(200));
        try (StateLock held = StateLock.acquire(state)) {
            CliTestSupport.Result r = CliTestSupport.run("run");

            assertEquals(1, r.exitCode());
            assertTrue(r.stderr().startsWith("run:"), r.stderr());
        } finally {
            RunCommand.setLockWaitForTesting(null);
        }
    }
}
