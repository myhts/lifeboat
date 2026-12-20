package dev.lifeboat.guard;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Live model call caps, kept in memory: 20 Caseworker replies per visitor, and a daily cap split into 100 live
 * calls for replays (the Investigator) and 200 for replies (the Caseworker) across all visitors (a wall-clock day;
 * the totals reset when the date changes). Recorded mode never comes here.
 */
public final class Caps {

    public static final int VISITOR_CAP = 20;
    public static final int REPLAY_DAILY_CAP = 100;
    public static final int REPLY_DAILY_CAP = 200;

    /** Which kind of model call is being capped. */
    public enum Kind {
        REPLAY("replay", REPLAY_DAILY_CAP),
        REPLY("reply", REPLY_DAILY_CAP);

        private final String label;
        private final int dailyCap;

        Kind(String label, int dailyCap) {
            this.label = label;
            this.dailyCap = dailyCap;
        }

        public String label() {
            return label;
        }

        public int dailyCap() {
            return dailyCap;
        }
    }

    /** How one model call is answered. */
    public enum Route { LIVE, RECORDED, RULES }

    /** A daily cap that is reached today: which one, and its limit. */
    public record Reached(Kind kind, int limit) {
    }

    private final Clock clock;
    private final Map<String, Integer> repliesByVisitor = new HashMap<>();
    private LocalDate day;
    private int replayCalls;
    private int replyCalls;
    private boolean replayCapNotified;
    private boolean replyCapNotified;
    private volatile BiConsumer<Kind, Integer> onDailyCap = (kind, limit) -> {
    };

    public Caps() {
        this(Clock.systemDefaultZone());
    }

    public Caps(Clock clock) {
        this.clock = clock;
    }

    /** Called once per cap, on the first call refused by that daily cap, on the thread that made that call. */
    public synchronized void onDailyCap(BiConsumer<Kind, Integer> listener) {
        this.onDailyCap = listener == null ? (kind, limit) -> {
        } : listener;
    }

    /** True when today's wall-clock day has already used up either daily cap; survives a fresh run. */
    public synchronized boolean dailyCapReached() {
        return reached() != null;
    }

    /** The daily cap reached today, reply first when both are; null when neither is reached. */
    public synchronized Reached reached() {
        if (!LocalDate.now(clock).equals(day)) {
            return null;
        }
        if (replyCalls >= REPLY_DAILY_CAP) {
            return new Reached(Kind.REPLY, REPLY_DAILY_CAP);
        }
        if (replayCalls >= REPLAY_DAILY_CAP) {
            return new Reached(Kind.REPLAY, REPLAY_DAILY_CAP);
        }
        return null;
    }

    /** Decides how one live call is answered; recorded mode never calls this. */
    public Route route(String visitorId, Kind kind) {
        boolean notify = false;
        BiConsumer<Kind, Integer> listener = null;
        Route route;
        synchronized (this) {
            LocalDate today = LocalDate.now(clock);
            if (!today.equals(day)) {
                day = today;
                replayCalls = 0;
                replyCalls = 0;
                replayCapNotified = false;
                replyCapNotified = false;
            }
            if (kind == Kind.REPLAY) {
                if (replayCalls >= REPLAY_DAILY_CAP) {
                    if (!replayCapNotified) {
                        replayCapNotified = true;
                        notify = true;
                    }
                    route = Route.RECORDED;
                } else {
                    replayCalls++;
                    route = Route.LIVE;
                }
            } else if (replyCalls >= REPLY_DAILY_CAP) {
                if (!replyCapNotified) {
                    replyCapNotified = true;
                    notify = true;
                }
                route = Route.RECORDED;
            } else {
                String visitor = visitorId == null || visitorId.isBlank() ? "anonymous" : visitorId;
                int used = repliesByVisitor.getOrDefault(visitor, 0);
                if (used >= VISITOR_CAP) {
                    route = Route.RULES;
                } else {
                    repliesByVisitor.put(visitor, used + 1);
                    replyCalls++;
                    route = Route.LIVE;
                }
            }
            if (notify) {
                listener = onDailyCap;
            }
        }
        // Run the listener outside the lock: it appends to the event log, and the snapshot holds the log lock
        // while asking whether the cap is reached.
        if (notify) {
            listener.accept(kind, kind.dailyCap());
        }
        return route;
    }
}
