package dev.lifeboat.caseworker;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.Tool;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.SeatDesk;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;

class CaseworkerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 1, 9, 0);
    private static final LocalDateTime NEXT = NOW.plusMinutes(10);
    private static final Rulebook RULEBOOK = Rulebook.load("/rules/rulebook.yaml");
    private static final Flight GROUNDED = new Flight("ZZ1", "MAN", "DUB",
            LocalDateTime.of(2027, 3, 1, 9, 0), LocalDateTime.of(2027, 3, 1, 10, 0), 10, false);
    private static final Flight MORNING = new Flight("ZZ2", "MAN", "DUB",
            LocalDateTime.of(2027, 3, 1, 10, 30), LocalDateTime.of(2027, 3, 1, 11, 30), 10, false);
    private static final Flight AFTERNOON = new Flight("ZZ3", "MAN", "DUB",
            LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
    private static final Passenger PASSENGER =
            new Passenger("P1", "Asha Abbott", "+44 7700 900001", "ZZ1", true, false, false, false);
    private static final DisruptionFacts FACTS = new DisruptionFacts(
            Set.of("ZZ1"), Duration.ofHours(4), DisruptionFacts.Confidence.MEDIUM, false, false, false);

    private final ReplayClock clock = new ReplayClock(NOW);
    private final Airline airline = new Airline(List.of(GROUNDED, MORNING, AFTERNOON), List.of(PASSENGER));
    private final SeatDesk seatDesk = new SeatDesk(airline, RULEBOOK);

    private static ModelClient model(AssistantTurn turn) {
        return new ModelClient() {
            @Override
            public AssistantTurn complete(ModelRequest request) {
                return turn;
            }

            @Override
            public String modelName() {
                return "auto";
            }
        };
    }

    private static AssistantTurn call(String tool, String arguments, String sentence) {
        return new AssistantTurn(sentence, List.of(new ToolCall("c1", tool, arguments)));
    }

    private CaseworkerAction reply(ModelClient model, String text, List<CaseworkerStep> steps) {
        Plan plan = seatDesk.planFor(PASSENGER, FACTS, NEXT);
        Caseworker caseworker = new Caseworker(new Guard(clock, Duration.ofSeconds(1)), model);
        CaseworkerContext context = new CaseworkerContext(
                PASSENGER, plan, seatDesk.options(PASSENGER), FACTS, text);
        return caseworker.handle(context, "visitor-1", steps::add);
    }

    @Test
    void aReplyWithARealNeedChangesThePassengersPlan() {
        List<CaseworkerStep> steps = new ArrayList<>();
        AtomicReference<ModelRequest> seen = new AtomicReference<>();
        ModelClient model = new ModelClient() {
            @Override
            public AssistantTurn complete(ModelRequest request) {
                seen.set(request);
                return call("rebook_to_flight", "{\"after\":\"12:00\"}", "I've moved you to the 13:00 flight.");
            }

            @Override
            public String modelName() {
                return "auto";
            }
        };

        Plan before = seatDesk.planFor(PASSENGER, FACTS, NEXT);
        assertThat(before.seat().id()).isEqualTo("ZZ2-1");
        Caseworker caseworker = new Caseworker(new Guard(clock, Duration.ofSeconds(1)), model);
        CaseworkerAction action = caseworker.handle(
                new CaseworkerContext(PASSENGER, before, seatDesk.options(PASSENGER), FACTS,
                        "I can't travel before noon"), "visitor-1", steps::add);

        SeatDesk.Applied applied = seatDesk.apply(PASSENGER, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(action.name()).isEqualTo(CaseworkerAction.REBOOK_TO_FLIGHT);
        assertThat(action.sentence()).isEqualTo("I've moved you to the 13:00 flight.");
        assertThat(applied.flagged()).isFalse();
        assertThat(applied.plan().seat().id()).isEqualTo("ZZ3-1");
        assertThat(applied.plan().seat().departure()).isEqualTo(LocalDateTime.of(2027, 3, 1, 13, 0));
        assertThat(seatDesk.seatBook().isHeld("ZZ2-1")).isFalse();
        assertThat(seatDesk.seatBook().isHeld("ZZ3-1")).isTrue();
        assertThat(steps).hasSize(1);
        assertThat(steps.getFirst().model()).isEqualTo("auto");
        assertThat(steps.getFirst().tool()).isEqualTo("rebook_to_flight");
        assertThat(seen.get().label()).isEqualTo("reply/b30081ccc6005609");
        assertThat(seen.get().toolNames()).containsExactly(
                "keep_plan", "hold_seat", "release_seat", "rebook_to_flight", "send_message",
                "flag_for_help", "propose_cancellation", "propose_restart_order");
    }

    @Test
    void anOffListActionFallsBackToPlainRules() {
        List<CaseworkerStep> steps = new ArrayList<>();
        CaseworkerAction action = reply(model(call("upgrade_passenger", "{}", "Done.")), "Let me forward.",
                steps);

        SeatDesk.Applied applied = seatDesk.apply(PASSENGER, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(action.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(action.sentence()).isNotBlank();
        assertThat(applied.flagged()).isTrue();
        assertThat(applied.plan().seat().id()).isEqualTo("ZZ2-1");
        assertThat(steps.getFirst().tool()).isEqualTo("fallback");
    }

    @Test
    void aFailingModelFallsBackToPlainRules() {
        ModelClient failing = new ModelClient() {
            @Override
            public AssistantTurn complete(ModelRequest request) {
                throw new IllegalStateException("model down");
            }
        };
        List<CaseworkerStep> steps = new ArrayList<>();
        CaseworkerAction action = reply(failing, "I can go tomorrow", steps);

        assertThat(action.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(action.sentence()).isNotBlank();
        assertThat(steps.getFirst().tool()).isEqualTo("fallback");
    }

    @Test
    void aTimedOutModelFallsBackToPlainRules() {
        ModelClient slow = request -> {
            LockSupport.parkNanos(Duration.ofSeconds(2).toNanos());
            return call("keep_plan", "{}", "Too late.");
        };
        List<CaseworkerStep> steps = new ArrayList<>();
        Plan plan = seatDesk.planFor(PASSENGER, FACTS, NEXT);
        Caseworker caseworker = new Caseworker(new Guard(clock, Duration.ofMillis(50)), slow);
        CaseworkerAction action = caseworker.handle(
                new CaseworkerContext(PASSENGER, plan, seatDesk.options(PASSENGER), FACTS, "Hello"),
                "visitor-1", steps::add);

        assertThat(action.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(steps.getFirst().tool()).isEqualTo("fallback");
    }

    @Test
    void noActionOrMoreThanOneActionFallsBackToPlainRules() {
        CaseworkerAction none = reply(model(AssistantTurn.text("No action.")), "Hello", new ArrayList<>());
        CaseworkerAction two = reply(model(new AssistantTurn("Two.",
                List.of(new ToolCall("c1", "keep_plan", "{}"), new ToolCall("c2", "release_seat", "{}")))),
                "Hello", new ArrayList<>());

        assertThat(none.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(two.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
    }

    @Test
    void badArgumentsFallBackToPlainRules() {
        List<CaseworkerStep> steps = new ArrayList<>();
        CaseworkerAction inventedSeat = reply(model(call("rebook_to_flight",
                "{\"seatId\":\"NW-DUB-9\"}", "Moved.")), "I want NW-DUB-9", steps);
        CaseworkerAction badTime = reply(model(call("rebook_to_flight",
                "{\"after\":\"tomorrow\"}", "Moved.")), "I can't travel before tomorrow", new ArrayList<>());

        assertThat(inventedSeat.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(badTime.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(steps.getFirst().tool()).isEqualTo("fallback");
    }

    @Test
    void aFlagForHelpIsReturnedWithNoPlanChange() {
        CaseworkerAction action = reply(model(call("flag_for_help", "{}",
                "I've flagged this for the duty manager; your plan is unchanged.")),
                "I'm travelling with my mother in a wheelchair", new ArrayList<>());

        SeatDesk.Applied applied = seatDesk.apply(PASSENGER, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(action.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(applied.flagged()).isTrue();
        assertThat(applied.plan().seat().id()).isEqualTo("ZZ2-1");
    }

    @Test
    void proposeCancellationIsFlaggedWithNoStateChange() {
        CaseworkerAction action = reply(model(call("propose_cancellation", "{}",
                "I've passed this to the duty manager.")), "Cancel it all", new ArrayList<>());

        SeatDesk.Applied applied = seatDesk.apply(PASSENGER, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(action.name()).isEqualTo(CaseworkerAction.FLAG_FOR_HELP);
        assertThat(applied.flagged()).isTrue();
        assertThat(applied.plan().seat().id()).isEqualTo("ZZ2-1");
    }

    @Test
    void theSentenceComesFromTheToolMessageArgument() {
        List<CaseworkerStep> steps = new ArrayList<>();
        CaseworkerAction action = reply(model(call("rebook_to_flight",
                "{\"after\":\"12:00\",\"message\":\"You're on the 13:00 flight.\"}", "")),
                "I can't travel before noon", steps);

        SeatDesk.Applied applied = seatDesk.apply(PASSENGER, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(action.name()).isEqualTo(CaseworkerAction.REBOOK_TO_FLIGHT);
        assertThat(action.sentence()).isEqualTo("You're on the 13:00 flight.");
        assertThat(action.arguments()).containsExactly(Map.entry("after", "12:00"));
        assertThat(steps.getFirst().result()).isEqualTo("You're on the 13:00 flight.");
        assertThat(applied.plan().seat().id()).isEqualTo("ZZ3-1");
    }

    @Test
    void theMessageContentIsUsedOnlyWhenTheMessageArgumentIsMissing() {
        CaseworkerAction fromContent = reply(model(call("keep_plan", "{}", "Your plan is unchanged.")),
                "Thanks", new ArrayList<>());
        CaseworkerAction fromArgument = reply(model(call("keep_plan",
                "{\"message\":\"Argument sentence.\"}", "Content sentence.")), "Thanks", new ArrayList<>());
        CaseworkerAction blankArgument = reply(model(call("keep_plan",
                "{\"message\":\"  \"}", "Content sentence.")), "Thanks", new ArrayList<>());

        assertThat(fromContent.sentence()).isEqualTo("Your plan is unchanged.");
        assertThat(fromArgument.sentence()).isEqualTo("Argument sentence.");
        assertThat(blankArgument.sentence()).isEqualTo("Content sentence.");
    }

    @Test
    void aValidActionWithNoSentenceGetsAPlainCodeTemplateSentence() {
        List<CaseworkerStep> steps = new ArrayList<>();
        CaseworkerAction action = reply(model(call("keep_plan", "{}", "")), "Thanks", steps);

        assertThat(action.name()).isEqualTo(CaseworkerAction.KEEP_PLAN);
        assertThat(action.sentence()).isEqualTo(Caseworker.templateFor(CaseworkerAction.KEEP_PLAN));
        assertThat(action.sentence()).isNotBlank();
        assertThat(steps.getFirst().tool()).isEqualTo("keep_plan");
        assertThat(steps.getFirst().thought()).isEmpty();
    }

    @Test
    void everyCaseworkerToolRequiresAMessageStringArgument() {
        for (Tool tool : Caseworker.TOOLS) {
            Map<?, ?> properties = (Map<?, ?>) tool.parameters().get("properties");
            assertThat(properties.containsKey("message")).isTrue();
            assertThat(((Map<?, ?>) properties.get("message")).get("type")).isEqualTo("string");
            assertThat(tool.parameters().get("required")).isEqualTo(List.of("message"));
        }
    }

    @Test
    void theModelCallLabelIsAHashOfTheNormalisedReplyNotTheText() {
        assertThat(Caseworker.label("  I can't   TRAVEL before noon "))
                .isEqualTo("reply/b30081ccc6005609")
                .doesNotContain("travel");
    }
}
