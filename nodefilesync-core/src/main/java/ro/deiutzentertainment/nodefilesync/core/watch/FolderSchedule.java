package ro.deiutzentertainment.nodefilesync.core.watch;

import java.time.Duration;
import java.time.Instant;

/**
 * When one folder next needs a sync or a version check. A change is sent once no further change has come for
 * the send delay; the server version is compared every check interval; the whole folder is synced every rescan
 * interval. A sync that left files not ready is retried after the send delay, then after twice as long each
 * time, up to five minutes (or the rescan interval when that is shorter). While the server cannot be reached nothing but those retries runs.
 * Holds no clock: every call is given the time.
 */
public final class FolderSchedule {

    static final Duration LONGEST_RETRY = Duration.ofMinutes(5);

    public enum Due { NONE, CHECK, SYNC }

    private final Duration checkEvery;
    private final Duration rescanEvery;
    private Backoff backoff;
    private Duration sendDelay;
    private Instant lastChange;
    private Instant nextCheck;
    private Instant nextRescan;
    private Instant retryAt;
    private boolean failing;
    private boolean syncWanted;

    /** A folder whose first sync is due at once. */
    public FolderSchedule(Duration sendDelay, Duration checkEvery, Duration rescanEvery, Instant now) {
        this.sendDelay = sendDelay;
        this.checkEvery = checkEvery;
        this.rescanEvery = rescanEvery;
        this.backoff = new Backoff(sendDelay, retryCap(rescanEvery));
        this.nextCheck = now.plus(checkEvery);
        this.nextRescan = now;
    }

    public void sendDelay(Duration delay) {
        if (delay.equals(sendDelay)) {
            return;
        }
        this.sendDelay = delay;
        this.backoff = new Backoff(delay, retryCap(rescanEvery));
    }

    /** A change in the folder was seen at this time. */
    public void changed(Instant at) {
        lastChange = at;
    }

    /** A sync is wanted as soon as possible. */
    public void syncNow() {
        syncWanted = true;
    }

    public boolean hasChange() {
        return lastChange != null;
    }

    public Due due(Instant now) {
        if (failing) {
            return reached(retryAt, now) ? Due.SYNC : Due.NONE;
        }
        if (syncWanted || (lastChange != null && reached(lastChange.plus(sendDelay), now))
                || (retryAt != null && reached(retryAt, now)) || reached(nextRescan, now)) {
            return Due.SYNC;
        }
        return reached(nextCheck, now) ? Due.CHECK : Due.NONE;
    }

    /** True when the only reason a sync is due is a change that has waited out the send delay. */
    public boolean onlyChangeDue(Instant now) {
        return !failing && !syncWanted && lastChange != null && reached(lastChange.plus(sendDelay), now)
                && (retryAt == null || !reached(retryAt, now)) && !reached(nextRescan, now);
    }

    /** The earliest time something is due; never before the epoch. */
    public Instant nextWake() {
        if (failing) {
            return retryAt;
        }
        if (syncWanted) {
            return Instant.EPOCH;
        }
        Instant wake = earlier(nextRescan, nextCheck);
        if (lastChange != null) {
            wake = earlier(wake, lastChange.plus(sendDelay));
        }
        return retryAt == null ? wake : earlier(wake, retryAt);
    }

    /** A sync begins: changes seen from now on count towards the next one. */
    public void syncStarted() {
        lastChange = null;
        syncWanted = false;
    }

    /**
     * A sync finished.
     *
     * @param unfinished files were not ready or are waiting, so the sync is tried again after a growing wait
     */
    public void syncFinished(Instant now, boolean unfinished) {
        failing = false;
        nextRescan = now.plus(rescanEvery);
        nextCheck = now.plus(checkEvery);
        if (unfinished) {
            retryAt = now.plus(backoff.next());
        } else {
            retryAt = null;
            backoff.reset();
        }
    }

    /** A sync or check could not finish (server unreachable or refusing); try again after a growing wait. */
    public void failed(Instant now) {
        failing = true;
        syncWanted = false;
        retryAt = now.plus(backoff.next());
    }

    /** A version check finished; a sync follows when the server's version differs from the synced one. */
    public void checked(Instant now, boolean differs) {
        failing = false;
        nextCheck = now.plus(checkEvery);
        if (differs) {
            syncWanted = true;
        }
    }

    private static Duration retryCap(Duration rescanEvery) {
        return rescanEvery.compareTo(LONGEST_RETRY) < 0 ? rescanEvery : LONGEST_RETRY;
    }

    private static boolean reached(Instant time, Instant now) {
        return !now.isBefore(time);
    }

    private static Instant earlier(Instant a, Instant b) {
        return a.isBefore(b) ? a : b;
    }
}
