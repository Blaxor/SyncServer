package ro.deiutzentertainment.nodefilesync.core.device;

/** Words for a device clock's offset from the server's clock, and whether it is large enough to warn about. */
public final class ClockOffset {

    private ClockOffset() {
    }

    /** For example "7m 5s ahead of the server"; under one second reads "in step with the server". */
    public static String describe(long offsetMillis) {
        long seconds = Math.abs(offsetMillis) / 1000;
        if (seconds == 0) {
            return "in step with the server";
        }
        String amount = seconds >= 60 ? (seconds / 60) + "m " + (seconds % 60) + "s" : seconds + "s";
        return amount + (offsetMillis > 0 ? " ahead of" : " behind") + " the server";
    }

    /** True when the offset is larger than the warning limit, either way. */
    public static boolean isWrong(long offsetMillis, long warningMillis) {
        return Math.abs(offsetMillis) > warningMillis;
    }
}
