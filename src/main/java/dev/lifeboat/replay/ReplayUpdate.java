package dev.lifeboat.replay;

import dev.lifeboat.facts.DisruptionFacts;
import java.time.Duration;

/**
 * One timed update of a replay, written in our own words.
 *
 * @param at                  scenario time since the start of the replay
 * @param bookingSystemHealthy whether the fake booking system is up; the replay sets the Alarm from this
 * @param backup              what probing the backup finds
 * @param otherAirlines       what probing other airlines finds
 * @param facts               what the replay knows to be true, used by the plain-rules fallback
 */
public record ReplayUpdate(
        String id,
        Duration at,
        String text,
        boolean bookingSystemHealthy,
        String backup,
        String otherAirlines,
        DisruptionFacts facts) {
}
