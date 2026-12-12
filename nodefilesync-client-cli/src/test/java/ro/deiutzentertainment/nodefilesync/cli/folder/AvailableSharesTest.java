package ro.deiutzentertainment.nodefilesync.cli.folder;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AvailableSharesTest {

    private static AvailableShares.Share share(String name, long size) {
        return new AvailableShares.Share(name, size);
    }

    @Test
    void sharesAreGroupedUnderTheirUpperParts() {
        List<String> lines = AvailableShares.format(List.of(
                share("project/nodefilesync", 300L * 1024 * 1024),
                share("project/in-sky", 2048),
                share("saves/rimworld", 10)));
        assertEquals(List.of(
                "project/  300.0 MiB",
                "  in-sky  2.0 KiB",
                "  nodefilesync  300.0 MiB",
                "saves/  10 B",
                "  rimworld  10 B"), lines);
    }

    @Test
    void aGroupShowsTheTotalOfEverythingUnderIt() {
        List<String> lines = AvailableShares.format(List.of(share("a/b/c", 100), share("a/b/d", 200), share("a/e", 50)));
        assertEquals(List.of(
                "a/  350 B",
                "  b/  300 B",
                "    c  100 B",
                "    d  200 B",
                "  e  50 B"), lines);
    }

    @Test
    void aShareWithoutGroupStandsAtTheTopLevel() {
        assertEquals(List.of("docs  5 B"), AvailableShares.format(List.of(share("docs", 5))));
    }

    @Test
    void entriesAreOrderedIgnoringCase() {
        List<String> lines = AvailableShares.format(List.of(share("b", 1), share("A", 1), share("c/x", 1)));
        assertEquals(List.of("A  1 B", "b  1 B", "c/  1 B", "  x  1 B"), lines);
    }

    @Test
    void noSharesGivesNoLines() {
        assertEquals(List.of(), AvailableShares.format(List.of()));
    }

    @Test
    void sizeOfAnEmptyShareIsShown() {
        assertEquals(List.of("g/  0 B", "  empty  0 B"), AvailableShares.format(List.of(share("g/empty", 0))));
    }
}
