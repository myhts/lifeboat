package dev.lifeboat.guard;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * Live model call caps, kept in memory: 20 live calls per visitor, and 300 live calls a day across all visitors
 * (a wall-clock day; the total resets when the date changes). Recorded mode never comes here.
 */
public final class Caps {

    public static final int VISITOR_CAP = 20;
    public static final int DAILY_CAP = 300;

    /** How one model call is answered. */
    public enum Route { LIVE, RECORDED, RULES }

    private final Clock clock;
    private final Map<String, Integer> callsByVisitor = new HashMap<>();
    private LocalDate day;
    private int dailyCalls;
    private boolean capNotified;
    private volatile Runnable onDailyCap = () -> {
    };

    public Caps() {
        this(Clock.systemDefaultZone());
    }

    public Caps(Clock clock) {
        this.clock = clock;
    }

    /** Called once, on the first call refused by the daily cap, on the thread that made that call. */
    public synchronized void onDailyCap(Runnable listener) {
        this.onDailyCap = listener == null ? () -> {
        } : listener;
    }

    /** True when today's wall-clock day has already used up the daily cap; survives a fresh run. */
    public synchronized boolean dailyCapReached() {
        return LocalDate.now(clock).equals(day) && dailyCalls >= DAILY_CAP;
    }

    /** Decides how one live call is answered; recorded mode never calls this. */
    public Route route(String visitorId) {
        boolean notify = false;
        Runnable listener = null;
        Route route;
        synchronized (this) {
            LocalDate today = LocalDate.now(clock);
            if (!today.equals(day)) {
                day = today;
                dailyCalls = 0;
                capNotified = false;
            }
            if (dailyCalls >= DAILY_CAP) {
                if (!capNotified) {
                    capNotified = true;
                    notify = true;
                    listener = onDailyCap;
                }
                route = Route.RECORDED;
            } else {
                String visitor = visitorId == null || visitorId.isBlank() ? "anonymous" : visitorId;
                int used = callsByVisitor.getOrDefault(visitor, 0);
                if (used >= VISITOR_CAP) {
                    route = Route.RULES;
                } else {
                    callsByVisitor.put(visitor, used + 1);
                    dailyCalls++;
                    route = Route.LIVE;
                }
            }
        }
        // Run the listener outside the lock: it appends to the event log, and the snapshot holds the log lock
        // while asking whether the cap is reached.
        if (notify) {
            listener.run();
        }
        return route;
    }
}
