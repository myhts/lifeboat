package dev.lifeboat.facts;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;

/**
 * The five facts about a disruption that everything Lifeboat does follows from (the brief, "The five facts").
 *
 * @param groundedFlights    1. which flights cannot go, by flight number
 * @param expectedLength     2. how long it will probably last
 * @param lengthConfidence   2. and how sure that is
 * @param otherAirlinesHit   3. whether other airlines are hit too
 * @param ownSystemsWorking  4. whether the airline's own systems are working
 * @param airlineAtFault     5. whether the airline is at fault, which decides what passengers are owed
 */
public record DisruptionFacts(
        Set<String> groundedFlights,
        Duration expectedLength,
        Confidence lengthConfidence,
        boolean otherAirlinesHit,
        boolean ownSystemsWorking,
        boolean airlineAtFault) {

    public enum Confidence { UNKNOWN, LOW, MEDIUM, HIGH }

    public DisruptionFacts {
        groundedFlights = Set.copyOf(groundedFlights);
        Objects.requireNonNull(expectedLength, "expectedLength");
        Objects.requireNonNull(lengthConfidence, "lengthConfidence");
    }

    /** The facts before any update: nothing grounded, nothing known about the length, systems working. */
    public static DisruptionFacts none() {
        return new DisruptionFacts(Set.of(), Duration.ZERO, Confidence.UNKNOWN, false, true, false);
    }
}
