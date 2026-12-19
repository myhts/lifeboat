package dev.lifeboat.investigator;

import dev.lifeboat.Json;
import dev.lifeboat.facts.DisruptionFacts;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import tools.jackson.databind.JsonNode;

/** Checks the Investigator's JSON answer against the five facts; anything missing or wrong is refused. */
final class FactsParser {

    private FactsParser() {
    }

    static Optional<DisruptionFacts> parse(String content) {
        try {
            JsonNode node = Json.MAPPER.readTree(content);
            JsonNode grounded = node.get("groundedFlights");
            if (grounded == null || !grounded.isArray()) {
                return Optional.empty();
            }
            List<String> flights = new ArrayList<>();
            for (JsonNode flight : grounded) {
                if (!flight.isString()) {
                    return Optional.empty();
                }
                flights.add(flight.asString());
            }
            long minutes = node.get("expectedLengthMinutes").asLong(-1);
            if (minutes < 0) {
                return Optional.empty();
            }
            DisruptionFacts.Confidence confidence =
                    DisruptionFacts.Confidence.valueOf(node.get("lengthConfidence").asString());
            return Optional.of(new DisruptionFacts(
                    Set.copyOf(flights),
                    Duration.ofMinutes(minutes),
                    confidence,
                    requiredBoolean(node, "otherAirlinesHit"),
                    requiredBoolean(node, "ownSystemsWorking"),
                    requiredBoolean(node, "airlineAtFault")));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static boolean requiredBoolean(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isBoolean()) {
            throw new IllegalArgumentException("missing boolean " + field);
        }
        return value.asBoolean();
    }
}
