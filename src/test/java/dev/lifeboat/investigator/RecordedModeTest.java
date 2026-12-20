package dev.lifeboat.investigator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.Json;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.replay.ReplayUpdate;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.core.type.TypeReference;

class RecordedModeTest {

    private static final DisruptionFacts REPLAY_FACTS = new DisruptionFacts(
            Set.of("ZZ101"), Duration.ofMinutes(360), DisruptionFacts.Confidence.MEDIUM,
            false, false, false);
    private static final ReplayUpdate UPDATE = new ReplayUpdate(
            "u01", Duration.ZERO, "Booking systems are down.", false,
            "The backup carries a third of requests.", "Other airlines are flying.", REPLAY_FACTS);
    private static final String ANSWER_JSON = """
            {"groundedFlights":["ZZ101"],"expectedLengthMinutes":300,"lengthConfidence":"HIGH",
             "otherAirlinesHit":false,"ownSystemsWorking":false,"airlineAtFault":false}""";

    private final ReplayClock clock = new ReplayClock(LocalDateTime.of(2027, 3, 1, 9, 0));

    private static Map<String, AssistantTurn> fixture() {
        return Map.of(
                "u01/step-1", new AssistantTurn("", List.of(new ToolCall("c1", "probe_backup", "{}"))),
                "u01/step-2", AssistantTurn.text(ANSWER_JSON));
    }

    private DisruptionFacts run(ModelClient client) {
        Investigator investigator = new Investigator(
                new Guard(clock, Duration.ofSeconds(1)), client, new FakeBookingSystem());
        return investigator.investigate(UPDATE, DisruptionFacts.none(), step -> {
        });
    }

    @Test
    void recordedModePlaysSavedAnswersWithZeroHttpCalls() {
        AtomicInteger httpCalls = new AtomicInteger();
        HttpTransport transport = (url, key, body) -> {
            httpCalls.incrementAndGet();
            throw new AssertionError("no HTTP call in recorded mode");
        };

        ModelClient client = ModelClients.create(
                "recorded", "key-that-must-not-be-used", false, fixture(), Path.of("unused"), transport);
        DisruptionFacts facts = run(client);

        assertThat(client.modelName()).isEqualTo("recorded");
        assertThat(httpCalls.get()).isZero();
        assertThat(facts.expectedLength()).isEqualTo(Duration.ofMinutes(300));
        assertThat(facts.lengthConfidence()).isEqualTo(DisruptionFacts.Confidence.HIGH);
    }

    @Test
    void noKeyAlsoUsesRecordedMode() {
        AtomicInteger httpCalls = new AtomicInteger();
        HttpTransport transport = (url, key, body) -> {
            httpCalls.incrementAndGet();
            throw new AssertionError("no HTTP call without a key");
        };

        ModelClient client = ModelClients.create(
                "live", "", false, fixture(), Path.of("unused"), transport);
        DisruptionFacts facts = run(client);

        assertThat(httpCalls.get()).isZero();
        assertThat(facts.expectedLength()).isEqualTo(Duration.ofMinutes(300));
    }

    @Test
    void aMissingRecordedAnswerFallsBackToRules() {
        AtomicInteger httpCalls = new AtomicInteger();
        HttpTransport transport = (url, key, body) -> {
            httpCalls.incrementAndGet();
            throw new AssertionError("no HTTP call in recorded mode");
        };

        ModelClient client = ModelClients.create(
                "recorded", "key", false, Map.of(), Path.of("unused"), transport);

        assertThat(run(client)).isEqualTo(REPLAY_FACTS);
        assertThat(httpCalls.get()).isZero();
    }

    @Test
    void replayOneFromU02OnwardPlaysEveryRecordedAnswerWithZeroHttpCalls() {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        Map<String, AssistantTurn> answers = RecordedModelClient.readClasspath("/recorded/answers.json");
        AtomicInteger httpCalls = new AtomicInteger();
        HttpTransport transport = (url, key, body) -> {
            httpCalls.incrementAndGet();
            throw new AssertionError("no HTTP call in recorded mode");
        };
        ModelClient client = ModelClients.create(
                "recorded", "key", false, answers, Path.of("unused"), transport);
        Investigator investigator = new Investigator(
                new Guard(clock, Duration.ofSeconds(1)), client, new FakeBookingSystem());

        List<ReplayUpdate> updates = script.updates().stream()
                .filter(update -> !update.id().equals("u01"))
                .toList();
        assertThat(updates).isNotEmpty();
        DisruptionFacts factsSoFar = DisruptionFacts.none();
        for (ReplayUpdate update : updates) {
            assertThat(answers).containsKeys(update.id() + "/step-1", update.id() + "/step-2");
            List<InvestigatorStep> steps = new ArrayList<>();
            factsSoFar = investigator.investigate(update, factsSoFar, steps::add);

            String recorded = answers.get(update.id() + "/step-2").content();
            assertThat(steps).extracting(InvestigatorStep::tool).contains("answer");
            assertThat(steps).extracting(InvestigatorStep::model).containsOnly("recorded");
            InvestigatorStep answer = steps.stream()
                    .filter(step -> step.tool().equals("answer"))
                    .findFirst().orElseThrow();
            assertThat(answer.result())
                    .contains("grounded flights")
                    .contains("confidence")
                    .doesNotContain("\"groundedFlights\"");
            assertThat(factsSoFar).isEqualTo(
                    DisruptionFacts.fromJson(Json.MAPPER.readTree(recorded)));
        }
        assertThat(httpCalls.get()).isZero();
    }

    @Test
    void liveModeCallsFireworksWithModelAuto() {
        AtomicInteger httpCalls = new AtomicInteger();
        StringBuilder seenBody = new StringBuilder();
        String response = "{\"choices\":[{\"message\":{\"content\":\""
                + ANSWER_JSON.replace("\"", "\\\"").replace("\n", "") + "\"}}]}";
        HttpTransport transport = (url, key, body) -> {
            httpCalls.incrementAndGet();
            seenBody.append(body);
            assertThat(url).isEqualTo("https://api.fireworks.ai/inference/v1/chat/completions");
            assertThat(key).isEqualTo("the-key");
            return response;
        };

        ModelClient client = ModelClients.create(
                "live", "the-key", false, Map.of(), Path.of("unused"), transport);
        DisruptionFacts facts = run(client);

        assertThat(client.modelName()).isEqualTo("auto");
        assertThat(httpCalls.get()).isEqualTo(1);
        assertThat(seenBody.toString()).contains("\"model\":\"auto\"");
        assertThat(facts.expectedLength()).isEqualTo(Duration.ofMinutes(300));
    }

    @Test
    void recordingSavesEachAnswerSoRecordedModeCanReplayIt(@TempDir Path dir) {
        Path file = dir.resolve("answers.json");
        String response = "{\"choices\":[{\"message\":{\"content\":\"\",\"tool_calls\":[{\"id\":\"c1\","
                + "\"type\":\"function\",\"function\":{\"name\":\"probe_backup\",\"arguments\":\"{}\"}}]}}]}";
        FireworksModelClient live = new FireworksModelClient(
                "the-key", (url, key, body) -> response, true, file);

        AssistantTurn saved = live.complete(
                new ModelRequest("u01/step-1", List.of(), List.of("probe_backup")));

        Map<String, AssistantTurn> reloaded =
                Json.MAPPER.readValue(file, new TypeReference<Map<String, AssistantTurn>>() {
                });
        assertThat(reloaded.get("u01/step-1")).isEqualTo(saved);
        assertThat(new RecordedModelClient(reloaded).complete(
                new ModelRequest("u01/step-1", List.of(), List.of()))).isEqualTo(saved);
    }
}
