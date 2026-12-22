package ro.deiutzentertainment.nodefilesync.core.watch;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** The files a sync could not send because they were locked or kept changing, and since when. */
public final class NotReadyFiles {

    private final Map<String, Instant> since = new HashMap<>();

    /** Replaces the list with the files the latest sync found not ready; each keeps the time it was first seen. */
    public void update(Set<String> paths, Instant now) {
        since.keySet().retainAll(paths);
        paths.forEach(p -> since.putIfAbsent(p, now));
    }

    /** Every file not ready, sorted. */
    public List<String> all() {
        return List.copyOf(new TreeSet<>(since.keySet()));
    }

    /** The files that have been not ready for at least the given time, sorted. */
    public List<String> changing(Instant now, Duration after) {
        return since.entrySet().stream().filter(e -> !now.isBefore(e.getValue().plus(after)))
                .map(Map.Entry::getKey).sorted().toList();
    }
}
