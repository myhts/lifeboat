package dev.lifeboat.replay;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * The one scenario clock (ADR 0006). The Replay owns it and advances it at the speed factor. It pauses while a
 * model call runs.
 */
public final class ReplayClock {

    private final LocalDateTime start;
    private Duration elapsed = Duration.ZERO;
    private boolean paused;

    public ReplayClock(LocalDateTime start) {
        this.start = start;
    }

    public synchronized LocalDateTime now() {
        return start.plus(elapsed);
    }

    /** Puts the clock back at the replay's start for a fresh run. */
    public synchronized void reset() {
        elapsed = Duration.ZERO;
        paused = false;
    }

    public synchronized boolean paused() {
        return paused;
    }

    public synchronized void pause() {
        paused = true;
    }

    public synchronized void resume() {
        paused = false;
    }

    /** Advances scenario time by wall time at the speed factor; returns what was added (zero while paused). */
    public synchronized Duration advanceWall(Duration wall, double speed) {
        if (paused) {
            return Duration.ZERO;
        }
        Duration added = Duration.ofNanos((long) (wall.toNanos() * speed));
        elapsed = elapsed.plus(added);
        return added;
    }
}
