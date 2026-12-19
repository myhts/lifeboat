package dev.lifeboat.facts;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import tools.jackson.databind.JsonNode;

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

    /** Reads the five facts strictly from JSON; a missing or wrongly typed field is refused. */
    public static DisruptionFacts fromJson(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw new IllegalArgumentException("facts must be a JSON object");
        }
        JsonNode grounded = node.get("groundedFlights");
        if (grounded == null || !grounded.isArray()) {
            throw new IllegalArgumentException("facts.groundedFlights must be an array");
        }
        List<String> flights = new ArrayList<>();
        for (JsonNode flight : grounded) {
            if (!flight.isString()) {
                throw new IllegalArgumentException("facts.groundedFlights must hold strings");
            }
            flights.add(flight.asString());
        }
        JsonNode minutes = node.get("expectedLengthMinutes");
        if (minutes == null || !minutes.isNumber() || !minutes.canConvertToLong()) {
            throw new IllegalArgumentException("facts.expectedLengthMinutes must be a number");
        }
        long length = minutes.asLong();
        if (length < 0) {
            throw new IllegalArgumentException("facts.expectedLengthMinutes must not be negative");
        }
        JsonNode confidence = node.get("lengthConfidence");
        if (confidence == null || !confidence.isString()) {
            throw new IllegalArgumentException("facts.lengthConfidence must be a string");
        }
        Confidence confidenceValue;
        try {
            confidenceValue = Confidence.valueOf(confidence.asString());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("facts.lengthConfidence is not a known value", e);
        }
        return new DisruptionFacts(
                Set.copyOf(flights),
                Duration.ofMinutes(length),
                confidenceValue,
                requiredBoolean(node, "otherAirlinesHit"),
                requiredBoolean(node, "ownSystemsWorking"),
                requiredBoolean(node, "airlineAtFault"));
    }

    private static boolean requiredBoolean(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isBoolean()) {
            throw new IllegalArgumentException("facts." + field + " must be a boolean");
        }
        return value.asBoolean();
    }
}
