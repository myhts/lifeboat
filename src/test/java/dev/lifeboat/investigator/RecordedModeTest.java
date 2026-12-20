package dev.lifeboat.investigator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.Json;
import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.caseworker.Caseworker;
import dev.lifeboat.caseworker.CaseworkerAction;
import dev.lifeboat.caseworker.CaseworkerContext;
import dev.lifeboat.caseworker.CaseworkerStep;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.FireworksModelClient;
import dev.lifeboat.model.HttpTransport;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelClients;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.RecordedModelClient;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.replay.ReplayUpdate;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.SeatDesk;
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
        return investigator.investigate(UPDATE, DisruptionFacts.none(), "visitor-1", step -> {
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
            factsSoFar = investigator.investigate(update, factsSoFar, "visitor-1", steps::add);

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
    void caseworkerPresetRepliesPlayRecordedAnswersWithZeroHttpCalls() {
        Map<String, AssistantTurn> answers = RecordedModelClient.readClasspath("/recorded/answers.json");
        AtomicInteger httpCalls = new AtomicInteger();
        HttpTransport transport = (url, key, body) -> {
            httpCalls.incrementAndGet();
            throw new AssertionError("no HTTP call in recorded mode");
        };
        ModelClient client = ModelClients.create(
                "recorded", "key", false, answers, Path.of("unused"), transport);
        Flight grounded = new Flight("ZZ1", "MAN", "MAD",
                LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
        Passenger passenger = new Passenger("P1", "Asha Abbott", "+44 7700 900001", "ZZ1",
                true, false, false, false);
        SeatDesk seatDesk = new SeatDesk(new Airline(List.of(grounded), List.of(passenger)),
                Rulebook.load("/rules/rulebook.yaml"));
        DisruptionFacts facts = new DisruptionFacts(Set.of("ZZ1"), Duration.ofHours(4),
                DisruptionFacts.Confidence.MEDIUM, false, false, false);
        LocalDateTime next = LocalDateTime.of(2027, 3, 1, 9, 10);
        Plan plan = seatDesk.planFor(passenger, facts, next);
        assertThat(plan.seat().id()).isEqualTo("NW-MAD-1");
        Caseworker caseworker = new Caseworker(
                new Guard(clock, Duration.ofSeconds(1)), client);
        List<CaseworkerStep> steps = new ArrayList<>();

        CaseworkerAction need = caseworker.handle(new CaseworkerContext(
                passenger, plan, seatDesk.options(passenger), facts, "I can't travel before 4pm"),
                "visitor-1", steps::add);
        SeatDesk.Applied moved = seatDesk.apply(passenger, need.name(), need.arguments(), facts, next);

        CaseworkerAction claim = caseworker.handle(new CaseworkerContext(
                passenger, moved.plan(), seatDesk.options(passenger), facts,
                "I'm travelling with my mother in a wheelchair"), "visitor-1", steps::add);
        SeatDesk.Applied flagged = seatDesk.apply(passenger, claim.name(), claim.arguments(), facts, next);

        CaseworkerAction tomorrow = caseworker.handle(new CaseworkerContext(
                passenger, flagged.plan(), seatDesk.options(passenger), facts, "I can go tomorrow"),
                "visitor-1", steps::add);
        SeatDesk.Applied released = seatDesk.apply(passenger, tomorrow.name(), tomorrow.arguments(), facts, next);

        assertThat(httpCalls.get()).isZero();
        assertThat(need.name()).isEqualTo(CaseworkerAction.REBOOK_TO_FLIGHT);
        assertThat(need.sentence()).isNotBlank();
        assertThat(moved.flagged()).isFalse();
        assertThat(moved.plan().seat().id()).isEqualTo("NW-MAD-2");
        assertThat(moved.plan().seat().departure()).isEqualTo(LocalDateTime.of(2027, 3, 1, 17, 0));
        assertThat(claim.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(claim.sentence()).isNotBlank();
        assertThat(flagged.flagged()).isTrue();
        assertThat(flagged.plan()).isEqualTo(moved.plan());
        assertThat(tomorrow.name()).isEqualTo(CaseworkerAction.RELEASE_SEAT);
        assertThat(tomorrow.sentence()).isNotBlank();
        assertThat(released.flagged()).isFalse();
        assertThat(released.plan().action()).isEqualTo(Plan.Action.TRAVEL_LATER);
        assertThat(seatDesk.seatBook().isHeld("NW-MAD-2")).isFalse();
        assertThat(steps).extracting(CaseworkerStep::model).containsOnly("recorded");
        assertThat(steps).extracting(CaseworkerStep::tool)
                .containsExactly("rebook_to_flight", "flag_for_help", "release_seat");
    }

    @Test
    void recordedAnswersFiveFactsMatchTheReplayFilesAnswerKey() {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        Map<String, AssistantTurn> answers = RecordedModelClient.readClasspath("/recorded/answers.json");
        int checked = 0;
        for (ReplayUpdate update : script.updates()) {
            AssistantTurn answer = answers.get(update.id() + "/step-2");
            if (answer == null) {
                continue;
            }
            checked++;
            assertThat(DisruptionFacts.fromJson(Json.MAPPER.readTree(answer.content())))
                    .as("recorded facts for " + update.id())
                    .isEqualTo(update.facts());
        }
        assertThat(checked).isEqualTo(8);
    }

    @Test
    void recordingSavesEachAnswerSoRecordedModeCanReplayIt(@TempDir Path dir) {
        Path file = dir.resolve("answers.json");
        String response = "{\"choices\":[{\"message\":{\"content\":\"\",\"tool_calls\":[{\"id\":\"c1\","
                + "\"type\":\"function\",\"function\":{\"name\":\"probe_backup\",\"arguments\":\"{}\"}}]}}]}";
        FireworksModelClient live = new FireworksModelClient(
                "the-key", (url, key, body) -> response, true, file);

        AssistantTurn saved = live.complete(
                new ModelRequest("u01/step-1", List.of(), Investigator.TOOLS));

        Map<String, AssistantTurn> reloaded =
                Json.MAPPER.readValue(file, new TypeReference<Map<String, AssistantTurn>>() {
                });
        assertThat(reloaded.get("u01/step-1")).isEqualTo(saved);
        assertThat(new RecordedModelClient(reloaded).complete(
                new ModelRequest("u01/step-1", List.of(), List.of()))).isEqualTo(saved);
    }
}
