package ro.deiutzentertainment.nodefilesync.server;

import java.util.ArrayList;
import java.util.List;

/** Problems the server owner should see, newest last. */
public final class AlertLog {

    public record Alert(long timeMillis, String message) {
    }

    private static final int MAX_ALERTS = 200;

    private final List<Alert> alerts = new ArrayList<>();

    public synchronized void add(String message) {
        alerts.add(new Alert(System.currentTimeMillis(), message));
        if (alerts.size() > MAX_ALERTS) {
            alerts.removeFirst();
        }
    }

    public synchronized List<Alert> list() {
        return List.copyOf(alerts);
    }
}
