package dev.lifeboat.replay;

import dev.lifeboat.Json;
import dev.lifeboat.facts.DisruptionFacts;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** A replay file: the start time and the timed updates, in our own words. */
public record ReplayScript(LocalDateTime start, List<ReplayUpdate> updates) {

    public static ReplayScript load(String resource) {
        try (InputStream in = ReplayScript.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalArgumentException("no replay resource " + resource);
            }
            JsonNode root = Json.MAPPER.readTree(in);
            List<ReplayUpdate> updates = new ArrayList<>();
            for (JsonNode node : root.get("updates")) {
                updates.add(update(node));
            }
            return new ReplayScript(LocalDateTime.parse(root.get("start").asString()), List.copyOf(updates));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ReplayUpdate update(JsonNode node) {
        JsonNode f = node.get("facts");
        List<String> grounded = new ArrayList<>();
        for (JsonNode flight : f.get("groundedFlights")) {
            grounded.add(flight.asString());
        }
        DisruptionFacts facts = new DisruptionFacts(
                java.util.Set.copyOf(grounded),
                Duration.ofMinutes(f.get("expectedLengthMinutes").asLong()),
                DisruptionFacts.Confidence.valueOf(f.get("lengthConfidence").asString()),
                f.get("otherAirlinesHit").asBoolean(),
                f.get("ownSystemsWorking").asBoolean(),
                f.get("airlineAtFault").asBoolean());
        return new ReplayUpdate(
                node.get("id").asString(),
                Duration.ofSeconds(node.get("atSeconds").asLong()),
                node.get("text").asString(),
                node.get("bookingSystemHealthy").asBoolean(),
                node.get("backup").asString(),
                node.get("otherAirlines").asString(),
                facts);
    }
}
