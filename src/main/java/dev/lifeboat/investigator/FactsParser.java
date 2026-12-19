package dev.lifeboat.investigator;

import dev.lifeboat.Json;
import dev.lifeboat.facts.DisruptionFacts;
import java.util.Optional;

/** Checks the Investigator's JSON answer against the five facts; anything missing or wrong is refused. */
final class FactsParser {

    private FactsParser() {
    }

    static Optional<DisruptionFacts> parse(String content) {
        try {
            return Optional.of(DisruptionFacts.fromJson(Json.MAPPER.readTree(content)));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }
}
