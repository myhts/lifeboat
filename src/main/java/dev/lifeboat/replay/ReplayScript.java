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

    /**
     * When Lifeboat's own copy of the flights and passengers was last refreshed: five minutes before the replay
     * starts. The refresh from a real booking system is not built; the copy here is the invented airline.
     */
    public LocalDateTime copyTakenAt() {
        return start.minusMinutes(5);
    }

    /** The scenario time of the update after this one, or null when it is the last. */
    public LocalDateTime nextUpdateAfter(String id) {
        for (int i = 0; i < updates.size(); i++) {
            if (updates.get(i).id().equals(id)) {
                return i + 1 < updates.size() ? start.plus(updates.get(i + 1).at()) : null;
            }
        }
        return null;
    }

    private static ReplayUpdate update(JsonNode node) {
        DisruptionFacts facts = DisruptionFacts.fromJson(node.get("facts"));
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
