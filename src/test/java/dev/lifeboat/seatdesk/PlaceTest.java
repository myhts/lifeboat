package dev.lifeboat.seatdesk;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.caseworker.Caseworker;
import dev.lifeboat.caseworker.CaseworkerAction;
import dev.lifeboat.caseworker.CaseworkerContext;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.rules.Rulebook;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlaceTest {

    private static final LocalDateTime START = LocalDateTime.of(2027, 3, 1, 9, 0);
    private static final LocalDateTime NEXT = START.plusMinutes(10);
    private static final Rulebook RULEBOOK = Rulebook.load("/rules/rulebook.yaml");
    private static final Flight GROUNDED = new Flight("ZZ1", "MAN", "DUB",
            LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
    private static final Passenger CLAIMANT =
            new Passenger("P1", "Asha Abbott", "+44 7700 900001", "ZZ1", false, false, false, false);
    private static final Passenger MEDICAL =
            new Passenger("P2", "Ben Bianchi", "+44 7700 900002", "ZZ1", false, false, false, true);
    private static final DisruptionFacts FACTS = new DisruptionFacts(
            Set.of("ZZ1"), Duration.ofHours(4), DisruptionFacts.Confidence.MEDIUM, false, false, false);

    private final ReplayClock clock = new ReplayClock(START);

    private static ModelClient modelReturning(String action, String sentence) {
        return new ModelClient() {
            @Override
            public AssistantTurn complete(dev.lifeboat.model.ModelRequest request) {
                return new AssistantTurn(sentence, List.of(new ToolCall("c1", action, "{}")));
            }

            @Override
            public String modelName() {
                return "auto";
            }
        };
    }

    private static CaseworkerAction reply(ReplayClock clock, SeatDesk desk, Passenger passenger, String action,
                                          String sentence, String text) {
        Plan plan = desk.planFor(passenger, FACTS, NEXT);
        Caseworker caseworker = new Caseworker(new Guard(clock, Duration.ofSeconds(1)),
                modelReturning(action, sentence));
        CaseworkerContext context = new CaseworkerContext(
                passenger, plan, desk.options(passenger), FACTS, text);
        return caseworker.handle(context, "visitor-1", step -> {
        });
    }

    @Test
    void aReplyClaimingANeedDoesNotMoveThePassengerForward() {
        SeatDesk desk = new SeatDesk(new Airline(List.of(GROUNDED), List.of(CLAIMANT, MEDICAL)), RULEBOOK);
        List<Passenger> rankingBefore = desk.ranking("ZZ1");
        assertThat(rankingBefore).extracting(Passenger::id).containsExactly("P2", "P1");

        CaseworkerAction action = reply(clock, desk, CLAIMANT, CaseworkerAction.FLAG_FOR_HELP,
                "I've flagged this for the duty manager; your plan is unchanged.",
                "I'm travelling with my mother in a wheelchair");
        Plan planBefore = desk.planOf("P1").orElseThrow();
        SeatDesk.Applied applied = desk.apply(CLAIMANT, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(applied.flagged()).isTrue();
        assertThat(applied.plan()).isEqualTo(planBefore);
        assertThat(desk.ranking("ZZ1")).extracting(Passenger::id).containsExactly("P2", "P1");
        assertThat(desk.seatBook().seatOf("P1")).isPresent();
        assertThat(desk.seatBook().isHeld(planBefore.seat().id())).isTrue();
    }

    @Test
    void aClaimThatWouldGetASeatIsFlaggedNotHeld() {
        List<Passenger> passengers = new ArrayList<>();
        passengers.add(CLAIMANT);
        for (int i = 1; i <= 9; i++) {
            passengers.add(new Passenger("H" + i, "Holder " + i, "+44 7700 90010" + i, "ZZ1",
                    false, false, false, false));
        }
        SeatDesk desk = new SeatDesk(new Airline(List.of(GROUNDED), passengers), RULEBOOK);
        for (int i = 1; i <= 9; i++) {
            desk.planFor(passengers.get(i), FACTS, NEXT);
        }
        Plan waiting = desk.planFor(CLAIMANT, FACTS, NEXT);
        assertThat(waiting.action()).isEqualTo(Plan.Action.WAIT_AT_HOME);
        assertThat(waiting.seat()).isNull();

        CaseworkerAction action = reply(clock, desk, CLAIMANT, CaseworkerAction.HOLD_SEAT,
                "I've held you a seat.", "Please hold me a seat");
        SeatDesk.Applied applied = desk.apply(CLAIMANT, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(applied.flagged()).isTrue();
        assertThat(applied.plan().action()).isEqualTo(Plan.Action.WAIT_AT_HOME);
        assertThat(applied.plan().seat()).isNull();
        assertThat(desk.seatBook().seatOf("P1")).isEmpty();
    }

    @Test
    void iCanTravelTomorrowFreesTheSeat() {
        SeatDesk desk = new SeatDesk(new Airline(List.of(GROUNDED), List.of(CLAIMANT)), RULEBOOK);
        Plan before = desk.planFor(CLAIMANT, FACTS, NEXT);
        assertThat(before.seat()).isNotNull();

        CaseworkerAction action = reply(clock, desk, CLAIMANT, CaseworkerAction.RELEASE_SEAT,
                "I've released your held seat.", "I can go tomorrow");
        SeatDesk.Applied applied = desk.apply(CLAIMANT, action.name(), action.arguments(), FACTS, NEXT);

        assertThat(applied.flagged()).isFalse();
        assertThat(applied.plan().action()).isEqualTo(Plan.Action.WAIT_AT_HOME);
        assertThat(applied.plan().seat()).isNull();
        assertThat(desk.seatBook().seatOf("P1")).isEmpty();
        assertThat(desk.seatBook().isHeld(before.seat().id())).isFalse();
    }

    @Test
    void aRebookCannotMoveThePassengerToAnEarlierSeat() {
        Flight late = new Flight("ZZ2", "MAN", "DUB",
                LocalDateTime.of(2027, 3, 1, 18, 0), LocalDateTime.of(2027, 3, 1, 19, 0), 10, false);
        SeatDesk desk = new SeatDesk(new Airline(List.of(GROUNDED, late), List.of(CLAIMANT)), RULEBOOK);
        Plan held = desk.planFor(CLAIMANT, FACTS, NEXT);
        assertThat(held.seat().id()).isEqualTo("ZZ2-1");
        assertThat(held.seat().departure()).isEqualTo(LocalDateTime.of(2027, 3, 1, 18, 0));
        assertThat(desk.options(CLAIMANT)).anyMatch(seat -> seat.id().equals("NW-DUB-1")
                && seat.departure().isBefore(held.seat().departure()));

        CaseworkerAction byTime = new CaseworkerAction(CaseworkerAction.REBOOK_TO_FLIGHT,
                Map.of("after", "14:00"), "Moved.");
        SeatDesk.Applied earlierTime =
                desk.apply(CLAIMANT, byTime.name(), byTime.arguments(), FACTS, NEXT);

        assertThat(earlierTime.flagged()).isTrue();
        assertThat(earlierTime.released()).isNull();
        assertThat(earlierTime.held()).isNull();
        assertThat(earlierTime.plan()).isEqualTo(held);
        assertThat(desk.planOf("P1")).contains(held);
        assertThat(desk.seatBook().seatOf("P1")).contains(held.seat());
        assertThat(desk.seatBook().isHeld("NW-DUB-1")).isFalse();

        CaseworkerAction bySeat = new CaseworkerAction(CaseworkerAction.REBOOK_TO_FLIGHT,
                Map.of("seatId", "NW-DUB-1"), "Moved.");
        SeatDesk.Applied earlierSeat =
                desk.apply(CLAIMANT, bySeat.name(), bySeat.arguments(), FACTS, NEXT);

        assertThat(earlierSeat.flagged()).isTrue();
        assertThat(earlierSeat.released()).isNull();
        assertThat(earlierSeat.held()).isNull();
        assertThat(earlierSeat.plan()).isEqualTo(held);
        assertThat(desk.planOf("P1")).contains(held);
        assertThat(desk.seatBook().seatOf("P1")).contains(held.seat());
        assertThat(desk.seatBook().isHeld("NW-DUB-1")).isFalse();
    }
}
