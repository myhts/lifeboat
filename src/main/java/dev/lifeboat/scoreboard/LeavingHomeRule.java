package dev.lifeboat.scoreboard;

import dev.lifeboat.airline.Flight;
import java.time.Duration;
import java.time.LocalDateTime;

/** The one rule for when a passenger leaves home, used by both scoreboard policies (ADR 0007). */
public final class LeavingHomeRule {

    /** A passenger leaves home two hours before the flight they are told to take. */
    public static final Duration BEFORE_DEPARTURE = Duration.ofHours(2);

    private LeavingHomeRule() {
    }

    public static LocalDateTime leaveAt(Flight flight) {
        return flight.departure().minus(BEFORE_DEPARTURE);
    }
}
