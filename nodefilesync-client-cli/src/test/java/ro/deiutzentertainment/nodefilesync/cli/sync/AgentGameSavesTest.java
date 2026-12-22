package ro.deiutzentertainment.nodefilesync.cli.sync;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;
import ro.deiutzentertainment.nodefilesync.core.watch.FolderStatus;
import ro.deiutzentertainment.nodefilesync.cli.agent.SyncAgent;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRecord;
import ro.deiutzentertainment.nodefilesync.core.folder.FolderRegistry;
import ro.deiutzentertainment.nodefilesync.core.folder.InMemoryFolderRegistry;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A game's save folder kept in sync between a PC and a laptop by two running agents and no command. */
class AgentGameSavesTest extends SyncDevicesTestBase {

    private static final Duration DELAY = Duration.ofMillis(300);

    private final List<SyncAgent> agents = new ArrayList<>();
    private final PrintStream quiet = new PrintStream(new ByteArrayOutputStream(), true);

    @AfterEach
    void stopAgents() {
        agents.forEach(SyncAgent::close);
    }

    private SyncAgent start(Device d) throws Exception {
        FolderRegistry registry = new InMemoryFolderRegistry();
        registry.add(new FolderRecord(FOLDER_ID, "Docs", d.dir, List.of("*.tmp", "*.bak"), true, DELAY));
        AgentSettings settings = new AgentSettings(Duration.ofMillis(500), Duration.ofHours(1), Duration.ofMinutes(5),
                Duration.ofSeconds(1), Duration.ofMillis(100));
        SyncAgent agent = new SyncAgent(registry, d.state, d.channel, d.credentials, settings, quiet, quiet);
        agents.add(agent);
        agent.start();
        await(() -> agent.status().stream().anyMatch(s -> s.lastSync() != null && s.watching()), "first sync");
        return agent;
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

    private static String readOrNull(Path file) {
        try {
            return Files.readString(file);
        } catch (Exception e) {
            return null;
        }
    }

    private void save(Device d, String name, String text) throws Exception {
        write(d.file(name), text, now() - 5_000);
    }

    @Test
    void d5_151_aSaveMadeOnThePcReachesTheLaptopWithNoCommand() throws Exception {
        start(pc);
        start(laptop);

        save(pc, "slot1.sav", "chapter 3, 12 hours");

        await(() -> "chapter 3, 12 hours".equals(readOrNull(laptop.file("slot1.sav"))), "slot1.sav on the laptop");
    }

    @Test
    void d5_152_aSessionOnTheLaptopComesBackToThePc() throws Exception {
        start(pc);
        start(laptop);
        save(pc, "slot1.sav", "chapter 3");
        await(() -> Files.exists(laptop.file("slot1.sav")), "first save on the laptop");

        write(laptop.file("slot1.sav"), "chapter 4, played on the laptop", now());

        await(() -> "chapter 4, played on the laptop".equals(readOrNull(pc.file("slot1.sav"))), "the new save on the pc");
    }

    @Test
    void d5_153_aGameThatSavesAgainAndAgainLeavesTheLaptopWithTheLastSave() throws Exception {
        start(pc);
        start(laptop);

        for (int i = 1; i <= 8; i++) {
            write(pc.file("autosave.sav"), "autosave number " + i, now() - 5_000 + i);
            Thread.sleep(120);
        }

        await(() -> "autosave number 8".equals(readOrNull(laptop.file("autosave.sav"))), "the last autosave");
    }

    @Test
    void d5_154_screenshotsInASubfolderSyncAndTemporaryAndBackupFilesDoNot() throws Exception {
        start(pc);
        start(laptop);

        save(pc, "slot1.sav.tmp", "half written");
        save(pc, "slot1.sav.bak", "old");
        save(pc, "screenshots/2026-12-12/shot1.png", "png bytes");
        save(pc, "slot1.sav", "done");

        await(() -> Files.exists(laptop.file("screenshots/2026-12-12/shot1.png")) && Files.exists(laptop.file("slot1.sav")),
                "screenshot and save on the laptop");
        Thread.sleep(500);
        assertFalse(Files.exists(laptop.file("slot1.sav.tmp")));
        assertFalse(Files.exists(laptop.file("slot1.sav.bak")));
    }

    @Test
    void d5_155_aSaveSlotDeletedOnThePcIsRemovedFromTheLaptopAfterTheHold() throws Exception {
        save(pc, "slot1.sav", "one");
        save(pc, "slot2.sav", "two");
        start(pc);
        start(laptop);
        await(() -> Files.exists(laptop.file("slot2.sav")), "both slots on the laptop");

        Files.delete(pc.file("slot2.sav"));

        await(() -> !Files.exists(laptop.file("slot2.sav")), "slot2.sav gone from the laptop");
        assertEquals("one", laptop.read("slot1.sav"));
    }

    @Test
    void d5_156_aLaptopThatWasOffGetsTheLatestSaveWhenItsAgentStartsAndNothingElse() throws Exception {
        start(pc);
        save(pc, "slot1.sav", "first");
        await(() -> Files.exists(onServer("slot1.sav")), "first save on the server");
        write(pc.file("slot1.sav"), "second, longer", now());
        await(() -> "second, longer".equals(readOrNull(onServer("slot1.sav"))), "second save on the server");

        start(laptop);

        await(() -> "second, longer".equals(readOrNull(laptop.file("slot1.sav"))), "the latest save on the laptop");
        assertEquals(List.of("slot1.sav"),
                laptop.names().stream().filter(n -> !n.equals(".nodefilesync-folder-id")).toList());
    }

    @Test
    void d5_157_aSaveWrittenWhileTheAgentWasStoppedIsSentWhenItStartsAgain() throws Exception {
        SyncAgent first = start(pc);
        save(pc, "slot1.sav", "before");
        await(() -> Files.exists(onServer("slot1.sav")), "slot1.sav on the server");
        first.close();

        write(pc.file("slot1.sav"), "written while the agent was stopped", now());
        start(pc);

        await(() -> "written while the agent was stopped".equals(readOrNull(onServer("slot1.sav"))),
                "the save sent at start");
        FolderStatus status = agents.get(agents.size() - 1).status().get(0);
        assertTrue(status.notReady().isEmpty());
    }
}
