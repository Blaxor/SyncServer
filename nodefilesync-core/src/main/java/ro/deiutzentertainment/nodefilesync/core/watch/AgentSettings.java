package ro.deiutzentertainment.nodefilesync.core.watch;

import ro.deiutzentertainment.nodefilesync.core.error.SettingException;

import java.time.Duration;
import java.util.function.UnaryOperator;

/**
 * The timings of the sync agent.
 *
 * @param versionCheck  how often the server's folder version is compared with the synced one
 * @param rescan        how often a whole folder is scanned and synced even when nothing changed
 * @param changingAfter how long a file may stay not ready before it is listed as changing
 * @param deletionHold  how long local deletions are held back before they are sent
 * @param poll          how often the folder list and the removal state are read again
 */
public record AgentSettings(Duration versionCheck, Duration rescan, Duration changingAfter, Duration deletionHold,
                            Duration poll) {

    public static final String VERSION_CHECK_VARIABLE = "NODEFILESYNC_VERSION_CHECK_SECONDS";
    public static final String RESCAN_VARIABLE = "NODEFILESYNC_RESCAN_SECONDS";

    /** How long local deletions are held back before they are sent, unless set otherwise. */
    public static final Duration DEFAULT_DELETION_HOLD = Duration.ofSeconds(60);

    /** The longest interval accepted for a check or a rescan. */
    public static final Duration LONGEST_INTERVAL = Duration.ofDays(7);

    public static final AgentSettings DEFAULT = new AgentSettings(Duration.ofMinutes(1), Duration.ofHours(1),
            Duration.ofMinutes(5), DEFAULT_DELETION_HOLD, Duration.ofSeconds(1));

    /** The defaults, with the check and rescan intervals taken from the environment when set. */
    public static AgentSettings fromEnvironment(UnaryOperator<String> environment) {
        Duration check = interval(environment, VERSION_CHECK_VARIABLE, DEFAULT.versionCheck);
        Duration rescan = interval(environment, RESCAN_VARIABLE, DEFAULT.rescan);
        return new AgentSettings(check, rescan, DEFAULT.changingAfter, DEFAULT.deletionHold, DEFAULT.poll);
    }

    private static Duration interval(UnaryOperator<String> environment, String name, Duration fallback) {
        String text = environment.apply(name);
        if (text == null || text.isBlank()) {
            return fallback;
        }
        long seconds;
        try {
            seconds = Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            throw new SettingException(name + " must be a whole number of seconds, not '" + text + "'");
        }
        if (seconds < 1 || seconds > LONGEST_INTERVAL.toSeconds()) {
            throw new SettingException(name + " must be between 1 and " + LONGEST_INTERVAL.toSeconds()
                    + " seconds, not " + seconds);
        }
        return Duration.ofSeconds(seconds);
    }
}
