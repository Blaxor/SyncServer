package ro.deiutzentertainment.nodefilesync.cli.agent;

import ro.deiutzentertainment.nodefilesync.core.watch.AgentSettings;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The agent's timings: defaults, and the check and rescan intervals set from the environment. */
class AgentSettingsTest {

    @Test
    void theDefaultsAreAMinuteForChecksAnHourForRescansAndFiveMinutesForChanging() {
        AgentSettings settings = AgentSettings.fromEnvironment(name -> null);

        assertEquals(Duration.ofMinutes(1), settings.versionCheck());
        assertEquals(Duration.ofHours(1), settings.rescan());
        assertEquals(Duration.ofMinutes(5), settings.changingAfter());
        assertEquals(Duration.ofSeconds(60), settings.deletionHold());
    }

    @Test
    void theEnvironmentSetsTheCheckAndRescanIntervals() {
        Map<String, String> env = Map.of(AgentSettings.VERSION_CHECK_VARIABLE, "10", AgentSettings.RESCAN_VARIABLE, "600");

        AgentSettings settings = AgentSettings.fromEnvironment(env::get);

        assertEquals(Duration.ofSeconds(10), settings.versionCheck());
        assertEquals(Duration.ofMinutes(10), settings.rescan());
    }

    @Test
    void aBlankValueKeepsTheDefault() {
        AgentSettings settings = AgentSettings.fromEnvironment(name -> " ");

        assertEquals(Duration.ofMinutes(1), settings.versionCheck());
    }

    @Test
    void aValueThatIsNotANumberIsRefusedByName() {
        Map<String, String> env = Map.of(AgentSettings.RESCAN_VARIABLE, "hourly");

        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> AgentSettings.fromEnvironment(env::get));

        assertTrue(e.getMessage().contains(AgentSettings.RESCAN_VARIABLE), e.getMessage());
    }

    @Test
    void zeroAndNegativeIntervalsAreRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> AgentSettings.fromEnvironment(Map.of(AgentSettings.VERSION_CHECK_VARIABLE, "0")::get));
        assertThrows(IllegalArgumentException.class,
                () -> AgentSettings.fromEnvironment(Map.of(AgentSettings.RESCAN_VARIABLE, "-5")::get));
    }

    @Test
    void anAbsurdlyLargeIntervalIsRefusedInsteadOfBreakingStartup() {
        assertThrows(IllegalArgumentException.class,
                () -> AgentSettings.fromEnvironment(Map.of(AgentSettings.RESCAN_VARIABLE, "9223372036854775807")::get));
        assertThrows(IllegalArgumentException.class,
                () -> AgentSettings.fromEnvironment(Map.of(AgentSettings.RESCAN_VARIABLE, "99999999999999999999")::get));
    }
}
