package dev.lifeboat.replay;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

/** Plays a replay's updates in order, squeezing scenario hours into about 90 seconds of wall time. */
public final class ReplayPlayer {

    /** How the player waits; tests pass a sleeper that does not sleep. */
    public interface Sleeper {
        void sleep(Duration wall);
    }

    private static final Duration TICK = Duration.ofMillis(50);

    private final ReplayClock clock;
    private final double speed;
    private final Sleeper sleeper;

    public ReplayPlayer(ReplayClock clock, double speed) {
        this(clock, speed, wall -> {
            try {
                Thread.sleep(wall);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("replay interrupted", e);
            }
        });
    }

    public ReplayPlayer(ReplayClock clock, double speed, Sleeper sleeper) {
        this.clock = clock;
        this.speed = speed;
        this.sleeper = sleeper;
    }

    public void play(List<ReplayUpdate> updates, Consumer<ReplayUpdate> sink) {
        Duration reached = Duration.ZERO;
        Duration tickScenario = Duration.ofNanos((long) (TICK.toNanos() * speed));
        for (ReplayUpdate update : updates) {
            if (Thread.currentThread().isInterrupted()) {
                return;
            }
            while (reached.compareTo(update.at()) < 0) {
                Duration remaining = update.at().minus(reached);
                Duration wall = remaining.compareTo(tickScenario) < 0
                        ? Duration.ofNanos((long) Math.ceil(remaining.toNanos() / speed))
                        : TICK;
                sleeper.sleep(wall);
                reached = reached.plus(clock.advanceWall(wall, speed));
            }
            sink.accept(update);
        }
    }
}
