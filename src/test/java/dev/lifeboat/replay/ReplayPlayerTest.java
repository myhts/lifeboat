package dev.lifeboat.replay;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.Json;
import dev.lifeboat.facts.DisruptionFacts;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ReplayPlayerTest {

    private static final LocalDateTime START = LocalDateTime.of(2027, 3, 1, 9, 0);

    private static ReplayUpdate update(String id, int atSeconds) {
        return new ReplayUpdate(id, Duration.ofSeconds(atSeconds), "update " + id, true, "ok", "flying",
                DisruptionFacts.none());
    }

    @Test
    void playsUpdatesInOrderAndSqueezesEightHoursIntoNinetySeconds() {
        ReplayClock clock = new ReplayClock(START);
        List<Duration> slept = new ArrayList<>();
        ReplayPlayer player = new ReplayPlayer(clock, 320, slept::add);
        List<ReplayUpdate> updates = List.of(
                update("u1", 0),
                update("u2", 10 * 60),
                update("u3", 4 * 3600),
                update("u4", 8 * 3600));
        List<String> seen = new ArrayList<>();

        player.play(updates, u -> seen.add(u.id()));

        assertThat(seen).containsExactly("u1", "u2", "u3", "u4");
        Duration wall = slept.stream().reduce(Duration.ZERO, Duration::plus);
        assertThat(wall.toMillis()).isBetween(89_990L, 90_010L);
        assertThat(clock.now()).isEqualTo(START.plusHours(8));
    }

    @Test
    void replayOneIsSixToElevenHoursOfUpdatesInOrder() {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");

        assertThat(script.updates()).isNotEmpty();
        assertThat(script.updates()).extracting(ReplayUpdate::at).isSorted();
        Duration length = script.updates().getLast().at();
        assertThat(length).isBetween(Duration.ofHours(6), Duration.ofHours(11));
    }

    @Test
    void malformedFactsAreRefused() {
        JsonNode missingField = Json.MAPPER.readTree("""
                {"groundedFlights":["ZZ101"],"expectedLengthMinutes":300,"lengthConfidence":"HIGH",
                 "otherAirlinesHit":false,"airlineAtFault":false}""");
        JsonNode wrongType = Json.MAPPER.readTree("""
                {"groundedFlights":["ZZ101"],"expectedLengthMinutes":"300","lengthConfidence":"HIGH",
                 "otherAirlinesHit":false,"ownSystemsWorking":false,"airlineAtFault":false}""");

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> DisruptionFacts.fromJson(missingField))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> DisruptionFacts.fromJson(wrongType))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theClockDoesNotMoveWhilePaused() {
        ReplayClock clock = new ReplayClock(START);

        clock.pause();
        assertThat(clock.advanceWall(Duration.ofSeconds(1), 320)).isEqualTo(Duration.ZERO);
        assertThat(clock.now()).isEqualTo(START);

        clock.resume();
        assertThat(clock.advanceWall(Duration.ofSeconds(1), 320)).isEqualTo(Duration.ofSeconds(320));
        assertThat(clock.now()).isEqualTo(START.plusSeconds(320));
    }
}
