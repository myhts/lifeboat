package dev.lifeboat.investigator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayUpdate;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class InvestigatorTest {

    private static final DisruptionFacts REPLAY_FACTS = new DisruptionFacts(
            Set.of("ZZ101"), Duration.ofMinutes(360), DisruptionFacts.Confidence.MEDIUM,
            false, false, false);
    private static final ReplayUpdate UPDATE = new ReplayUpdate(
            "u01", Duration.ZERO, "Booking systems are down.", false,
            "The backup carries a third of requests.", "Other airlines are flying.", REPLAY_FACTS);
    private static final String MODEL_FACTS_JSON = """
            {"groundedFlights":["ZZ101"],"expectedLengthMinutes":300,"lengthConfidence":"HIGH",
             "otherAirlinesHit":false,"ownSystemsWorking":false,"airlineAtFault":false}""";

    private final ReplayClock clock = new ReplayClock(LocalDateTime.of(2027, 3, 1, 9, 0));
    private final FakeBookingSystem bookingSystem = new FakeBookingSystem();

    private Investigator investigator(ModelClient model) {
        return new Investigator(new Guard(clock, Duration.ofSeconds(1)), model, bookingSystem);
    }

    private static AssistantTurn call(String tool) {
        return new AssistantTurn("", List.of(new ToolCall("c1", tool, "{}")));
    }

    private static ModelClient scripted(Map<String, AssistantTurn> turns, AtomicInteger calls) {
        return new ModelClient() {
            @Override
            public AssistantTurn complete(ModelRequest request) {
                calls.incrementAndGet();
                AssistantTurn turn = turns.get(request.label());
                if (turn == null) {
                    throw new IllegalStateException("no fixture for " + request.label());
                }
                return turn;
            }

            @Override
            public String modelName() {
                return "auto";
            }
        };
    }

    @Test
    void probesInOrderKeepsEveryStepAndReturnsTheModelsFacts() {
        bookingSystem.setHealthy(false);
        AtomicInteger calls = new AtomicInteger();
        ModelClient model = scripted(Map.of(
                "u01/step-1", call("probe_booking_system"),
                "u01/step-2", call("probe_backup"),
                "u01/step-3", call("probe_other_airlines"),
                "u01/step-4", AssistantTurn.text(MODEL_FACTS_JSON)), calls);
        List<InvestigatorStep> steps = new ArrayList<>();

        DisruptionFacts facts = investigator(model).investigate(UPDATE, DisruptionFacts.none(), "visitor-1", steps::add);

        assertThat(steps).extracting(InvestigatorStep::tool)
                .containsExactly("probe_booking_system", "probe_backup", "probe_other_airlines", "answer");
        assertThat(steps).extracting(InvestigatorStep::model).containsOnly("auto");
        assertThat(steps.get(0).result()).contains("down");
        assertThat(steps.get(1).result()).isEqualTo(UPDATE.backup());
        assertThat(steps.get(2).result()).isEqualTo(UPDATE.otherAirlines());
        assertThat(facts.expectedLength()).isEqualTo(Duration.ofMinutes(300));
        assertThat(facts.lengthConfidence()).isEqualTo(DisruptionFacts.Confidence.HIGH);
        assertThat(calls.get()).isEqualTo(4);
    }

    @Test
    void theLoopStopsAtFiveStepsAndRulesFillTheFacts() {
        AtomicInteger calls = new AtomicInteger();
        ModelClient alwaysProbing = request -> {
            calls.incrementAndGet();
            return call("probe_backup");
        };
        List<InvestigatorStep> steps = new ArrayList<>();

        DisruptionFacts facts = investigator(alwaysProbing).investigate(UPDATE, DisruptionFacts.none(), "visitor-1", steps::add);

        assertThat(calls.get()).isEqualTo(5);
        assertThat(steps).hasSize(5);
        assertThat(facts).isEqualTo(REPLAY_FACTS);
    }

    @Test
    void uncheckedJsonFallsBackToRules() {
        ModelClient badJson = request -> AssistantTurn.text("not json");

        DisruptionFacts facts = investigator(badJson).investigate(UPDATE, DisruptionFacts.none(), "visitor-1", step -> {
        });

        assertThat(facts).isEqualTo(REPLAY_FACTS);
    }

    @Test
    void jsonMissingAFactFieldFallsBackToRules() {
        ModelClient missingField = request -> AssistantTurn.text("""
                {"groundedFlights":["ZZ101"],"expectedLengthMinutes":300,"lengthConfidence":"HIGH",
                 "otherAirlinesHit":false,"airlineAtFault":false}""");

        DisruptionFacts facts = investigator(missingField).investigate(UPDATE, DisruptionFacts.none(), "visitor-1", step -> {
        });

        assertThat(facts).isEqualTo(REPLAY_FACTS);
    }

    @Test
    void aFailingModelFallsBackToRules() {
        ModelClient failing = request -> {
            throw new IllegalStateException("model down");
        };
        Investigator investigator = investigator(failing);

        DisruptionFacts facts = investigator.investigate(UPDATE, DisruptionFacts.none(), "visitor-1", step -> {
        });

        assertThat(facts).isEqualTo(REPLAY_FACTS);
        assertThat(investigator.facts()).isEqualTo(REPLAY_FACTS);
    }
}
