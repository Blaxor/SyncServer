package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.NotReadyFiles;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The files not ready, and which of them have stayed so long enough to show as changing. */
class NotReadyFilesTest {

    private static final Instant T0 = Instant.parse("2026-12-12T10:00:00Z");
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);

    @Test
    void aFileNotReadyIsListedButNotChangingAtFirst() {
        NotReadyFiles files = new NotReadyFiles();
        files.update(Set.of("save.dat"), T0);

        assertEquals(List.of("save.dat"), files.all());
        assertEquals(List.of(), files.changing(T0.plusSeconds(30), FIVE_MINUTES));
    }

    @Test
    void aFileNotReadyForFiveMinutesIsChanging() {
        NotReadyFiles files = new NotReadyFiles();
        files.update(Set.of("save.dat"), T0);
        files.update(Set.of("save.dat"), T0.plusSeconds(200));

        assertEquals(List.of("save.dat"), files.changing(T0.plusSeconds(300), FIVE_MINUTES));
    }

    @Test
    void aFileThatIsReadyAgainLeavesTheListAndStartsOverIfItReturns() {
        NotReadyFiles files = new NotReadyFiles();
        files.update(Set.of("save.dat"), T0);
        files.update(Set.of(), T0.plusSeconds(100));
        files.update(Set.of("save.dat"), T0.plusSeconds(200));

        assertEquals(List.of(), files.changing(T0.plusSeconds(400), FIVE_MINUTES));
        assertEquals(List.of("save.dat"), files.changing(T0.plusSeconds(500), FIVE_MINUTES));
    }

    @Test
    void listsAreSorted() {
        NotReadyFiles files = new NotReadyFiles();
        files.update(Set.of("b", "a", "c"), T0);

        assertEquals(List.of("a", "b", "c"), files.all());
    }
}
