package dev.lifeboat.seatdesk;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.caseworker.CaseworkerAction;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.rules.Rulebook;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SeatDeskTest {

    private static final LocalDateTime START = LocalDateTime.of(2027, 3, 1, 9, 0);
    private static final Rulebook RULEBOOK = Rulebook.load("/rules/rulebook.yaml");
    private static final Flight GROUNDED =
            new Flight("ZZ1", "MAN", "DUB", LocalDateTime.of(2027, 3, 1, 13, 0),
                    LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
    private static final Flight LATER =
            new Flight("ZZ2", "MAN", "DUB", LocalDateTime.of(2027, 3, 1, 18, 0),
                    LocalDateTime.of(2027, 3, 1, 19, 0), 10, true);

    private static Passenger passenger(String id, boolean atAirport, boolean onward, boolean child, boolean medical) {
        return new Passenger(id, "Test " + id, "+44 7700 900001", "ZZ1", atAirport, onward, child, medical);
    }

    private static DisruptionFacts facts(Duration expected) {
        return new DisruptionFacts(Set.of("ZZ1"), expected, DisruptionFacts.Confidence.MEDIUM,
                false, false, false);
    }

    @Test
    void ranksFromRecordsWithAirportFirstThenOnwardThenChildThenMedicalThenLastFlight() {
        List<Passenger> passengers = List.of(
                passenger("P1", false, false, false, false),
                passenger("P2", false, false, false, true),
                passenger("P3", false, false, true, false),
                passenger("P4", false, true, false, false),
                passenger("P5", true, false, false, false),
                passenger("P6", false, true, true, true));
        Airline airline = new Airline(List.of(GROUNDED), passengers);
        SeatDesk desk = new SeatDesk(airline, RULEBOOK);

        assertThat(desk.ranking("ZZ1")).extracting(Passenger::id)
                .containsExactly("P5", "P6", "P4", "P3", "P2", "P1");
        assertThat(desk.topRanked("ZZ1")).map(Passenger::id).contains("P5");
    }

    @Test
    void holdsASeatOnALaterFlightOfOursWhenOneIsFree() {
        List<Passenger> passengers = List.of(passenger("P1", true, false, false, false));
        List<Passenger> onLater = new java.util.ArrayList<>();
        for (int i = 0; i < 9; i++) {
            onLater.add(new Passenger("L" + i, "Later", "+44 7700 900100", "ZZ2",
                    false, false, false, false));
        }
        passengers = new java.util.ArrayList<>(passengers);
        passengers.addAll(onLater);
        SeatDesk desk = new SeatDesk(new Airline(List.of(GROUNDED, LATER), passengers), RULEBOOK);

        Plan plan = desk.planFor(passengers.getFirst(), facts(Duration.ofHours(6)), START.plusHours(1));

        assertThat(plan.action()).isEqualTo(Plan.Action.COME);
        assertThat(plan.seat()).isNotNull();
        assertThat(plan.seat().flightNumber()).isEqualTo("ZZ2");
        assertThat(plan.seat().carrier()).isEqualTo("ZZ");
        assertThat(plan.seat().departure()).isAfter(GROUNDED.departure());
    }

    @Test
    void fallsBackToAnInventedSeatOnAnotherAirlineAndNeverHoldsTheSameSeatTwice() {
        List<Passenger> passengers = List.of(
                passenger("P1", true, false, false, false),
                passenger("P2", false, true, false, false));
        SeatDesk desk = new SeatDesk(new Airline(List.of(GROUNDED), passengers), RULEBOOK);

        Plan first = desk.planFor(passengers.get(0), facts(Duration.ofHours(6)), START);
        Plan second = desk.planFor(passengers.get(1), facts(Duration.ofHours(6)), START);

        assertThat(first.action()).isEqualTo(Plan.Action.COME);
        assertThat(second.action()).isEqualTo(Plan.Action.COME);
        assertThat(first.seat().carrier()).isNotEqualTo("ZZ");
        assertThat(second.seat().carrier()).isNotEqualTo("ZZ");
        assertThat(first.seat().id()).isNotEqualTo(second.seat().id());
        assertThat(desk.seatBook().hold(first.seat(), "P9")).isFalse();
    }

    @Test
    void optionsListTheSeatsItCanOfferInDepartureOrder() {
        Flight grounded = new Flight("ZZ1", "MAN", "DUB",
                LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
        Passenger p1 = new Passenger("P1", "Asha", "+44 7700 900001", "ZZ1", true, false, false, false);
        Passenger p2 = new Passenger("P2", "Ben", "+44 7700 900002", "ZZ1", false, false, false, false);
        SeatDesk desk = new SeatDesk(new Airline(List.of(grounded), List.of(p1, p2)), RULEBOOK);

        Plan first = desk.planFor(p1, facts(Duration.ofHours(4)), START);
        Plan second = desk.planFor(p2, facts(Duration.ofHours(4)), START);

        List<Seat> options = desk.options(p1);
        assertThat(first.seat().id()).isEqualTo("NW-DUB-1");
        assertThat(first.seat().departure()).isEqualTo(LocalDateTime.of(2027, 3, 1, 15, 0));
        assertThat(second.seat().id()).isEqualTo("NW-DUB-2");
        assertThat(options).extracting(Seat::id).doesNotContain("NW-DUB-2");
        assertThat(options).extracting(Seat::departure).isSorted();
        assertThat(options).filteredOn(seat -> seat.departure().getHour() >= 16).first()
                .extracting(Seat::id).isEqualTo("AL-DUB-2");
    }

    @Test
    void theNextOptionAfterFourPmIsTheSecondWave() {
        Flight grounded = new Flight("ZZ1", "MAN", "MAD",
                LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
        Passenger p1 = new Passenger("P1", "Asha", "+44 7700 900001", "ZZ1", true, false, false, false);
        SeatDesk desk = new SeatDesk(new Airline(List.of(grounded), List.of(p1)), RULEBOOK);

        Plan plan = desk.planFor(p1, facts(Duration.ofHours(4)), START);
        List<Seat> options = desk.options(p1);

        assertThat(plan.seat().id()).isEqualTo("NW-MAD-1");
        assertThat(plan.seat().departure()).isEqualTo(LocalDateTime.of(2027, 3, 1, 15, 0));
        assertThat(options).filteredOn(seat -> seat.departure().getHour() >= 16).first()
                .satisfies(seat -> {
                    assertThat(seat.id()).isEqualTo("NW-MAD-2");
                    assertThat(seat.departure()).isEqualTo(LocalDateTime.of(2027, 3, 1, 17, 0));
                });
    }

    @Test
    void releaseFreesTheSeatAndGivesThePassengerTheirOwnTravelLaterPlan() {
        Flight grounded = new Flight("ZZ1", "MAN", "DUB",
                LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
        Passenger p1 = new Passenger("P1", "Asha", "+44 7700 900001", "ZZ1", true, false, false, false);
        SeatDesk desk = new SeatDesk(new Airline(List.of(grounded), List.of(p1)), RULEBOOK);
        Plan plan = desk.planFor(p1, facts(Duration.ofHours(4)), START);

        SeatDesk.Applied travelLater = desk.apply(p1,
                CaseworkerAction.RELEASE_SEAT, java.util.Map.of(),
                facts(Duration.ofHours(4)), START.plusMinutes(10));

        assertThat(travelLater.flagged()).isFalse();
        assertThat(travelLater.asAsked()).isTrue();
        assertThat(travelLater.plan().action()).isEqualTo(Plan.Action.TRAVEL_LATER);
        assertThat(travelLater.plan().seat()).isNull();
        assertThat(travelLater.released()).isEqualTo(plan.seat());
        assertThat(travelLater.held()).isNull();
        assertThat(desk.seatBook().isHeld(plan.seat().id())).isFalse();
        assertThat(desk.seatBook().seatOf("P1")).isEmpty();

        Plan again = desk.planFor(p1, facts(Duration.ofHours(6)), START);
        assertThat(again.action()).isEqualTo(Plan.Action.TRAVEL_LATER);
        assertThat(again.seat()).isNull();

        SeatDesk.Applied noSeat = desk.apply(p1,
                CaseworkerAction.RELEASE_SEAT, java.util.Map.of(),
                facts(Duration.ofHours(6)), START.plusMinutes(20));
        assertThat(noSeat.asAsked()).isFalse();
        assertThat(noSeat.flagged()).isFalse();
        assertThat(SeatDesk.outcomeSentence(CaseworkerAction.RELEASE_SEAT, noSeat))
                .contains("don't have a held seat");
    }

    @Test
    void owedComesFromTheRulebookOnlyForGroundedFlights() {
        Flight grounded = new Flight("ZZ1", "MAN", "DUB",
                LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
        Flight flying = new Flight("ZZ2", "MAN", "EDI",
                LocalDateTime.of(2027, 3, 1, 18, 0), LocalDateTime.of(2027, 3, 1, 19, 0), 10, true);
        Passenger p1 = new Passenger("P1", "Asha", "+44 7700 900001", "ZZ1", true, false, false, false);
        Passenger p2 = new Passenger("P2", "Ben", "+44 7700 900002", "ZZ2", false, false, false, false);
        DisruptionFacts atFault = new DisruptionFacts(Set.of("ZZ1"), Duration.ofHours(6),
                DisruptionFacts.Confidence.HIGH, false, false, true);
        SeatDesk desk = new SeatDesk(new Airline(List.of(grounded, flying), List.of(p1, p2)),
                new Rulebook(Duration.ofHours(6), 220, 40));

        desk.planGrounded(atFault, START);

        assertThat(desk.owed(p1, atFault)).isEqualTo(220);
        assertThat(desk.owedOf("P1")).contains(220);
        assertThat(desk.owed(p2, atFault)).isZero();
        assertThat(desk.owed(p1, facts(Duration.ofHours(6)))).isEqualTo(40);
        assertThat(desk.planOf("P2")).isEmpty();
    }

    @Test
    void aRefusedRebookIsNotAppliedAsAskedAndGetsAPlainCodeSentence() {
        Flight grounded = new Flight("ZZ1", "MAN", "DUB",
                LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
        Passenger p1 = new Passenger("P1", "Asha", "+44 7700 900001", "ZZ1", true, false, false, false);
        SeatDesk desk = new SeatDesk(new Airline(List.of(grounded), List.of(p1)), RULEBOOK);
        desk.planFor(p1, facts(Duration.ofHours(4)), START);

        SeatDesk.Applied invented = desk.apply(p1, CaseworkerAction.REBOOK_TO_FLIGHT,
                java.util.Map.of("seatId", "NW-DUB-9"), facts(Duration.ofHours(4)), START);

        assertThat(invented.flagged()).isTrue();
        assertThat(invented.asAsked()).isFalse();
        assertThat(SeatDesk.outcomeSentence(CaseworkerAction.REBOOK_TO_FLIGHT, invented))
                .isEqualTo("I've flagged your message for the duty manager; your plan is unchanged.");
        SeatDesk.Applied keep = desk.apply(p1, CaseworkerAction.KEEP_PLAN,
                java.util.Map.of(), facts(Duration.ofHours(4)), START);
        assertThat(keep.asAsked()).isTrue();
        SeatDesk.Applied flag = desk.apply(p1, CaseworkerAction.FLAG_FOR_HELP,
                java.util.Map.of(), facts(Duration.ofHours(4)), START);
        assertThat(flag.asAsked()).isTrue();
    }

    @Test
    void rebookMovesToTheEarliestOptionAfterTheTimeOrANamedSeat() {
        Flight grounded = new Flight("ZZ1", "MAN", "DUB",
                LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
        Passenger p1 = new Passenger("P1", "Asha", "+44 7700 900001", "ZZ1", true, false, false, false);
        SeatDesk desk = new SeatDesk(new Airline(List.of(grounded), List.of(p1)), RULEBOOK);
        desk.planFor(p1, facts(Duration.ofHours(4)), START);

        SeatDesk.Applied after = desk.apply(p1,
                CaseworkerAction.REBOOK_TO_FLIGHT, java.util.Map.of("after", "16:00"),
                facts(Duration.ofHours(4)), START.plusMinutes(10));

        assertThat(after.flagged()).isFalse();
        assertThat(after.plan().seat().id()).isEqualTo("NW-DUB-2");
        assertThat(after.plan().seat().departure()).isEqualTo(LocalDateTime.of(2027, 3, 1, 17, 0));
        assertThat(after.released().id()).isEqualTo("NW-DUB-1");
        assertThat(after.held().id()).isEqualTo("NW-DUB-2");
        assertThat(desk.seatBook().isHeld("NW-DUB-1")).isFalse();
        assertThat(desk.seatBook().isHeld("NW-DUB-2")).isTrue();

        SeatDesk.Applied named = desk.apply(p1,
                CaseworkerAction.REBOOK_TO_FLIGHT, java.util.Map.of("seatId", "NW-DUB-3"),
                facts(Duration.ofHours(4)), START.plusMinutes(20));

        assertThat(named.flagged()).isFalse();
        assertThat(named.plan().seat().id()).isEqualTo("NW-DUB-3");
        assertThat(named.released().id()).isEqualTo("NW-DUB-2");
        assertThat(named.held().id()).isEqualTo("NW-DUB-3");
        assertThat(desk.seatBook().isHeld("NW-DUB-2")).isFalse();
        assertThat(desk.seatBook().isHeld("NW-DUB-3")).isTrue();

        SeatDesk.Applied invented = desk.apply(p1,
                CaseworkerAction.REBOOK_TO_FLIGHT, java.util.Map.of("seatId", "NW-DUB-9"),
                facts(Duration.ofHours(4)), START.plusMinutes(30));

        assertThat(invented.flagged()).isTrue();
        assertThat(invented.released()).isNull();
        assertThat(invented.held()).isNull();
        assertThat(invented.plan().seat().id()).isEqualTo("NW-DUB-3");
    }

    @Test
    void theWaitAtHomeLineComesFromTheRulebook() {
        Rulebook six = new Rulebook(Duration.ofHours(6), 220, 0);
        Rulebook eight = new Rulebook(Duration.ofHours(8), 220, 0);
        assertThat(lastPassengerPlan(six, Duration.ofHours(7)).action())
                .isEqualTo(Plan.Action.CANCELLED);
        assertThat(lastPassengerPlan(eight, Duration.ofHours(7)).action())
                .isEqualTo(Plan.Action.WAIT_AT_HOME);
    }

    private static Plan lastPassengerPlan(Rulebook rulebook, Duration expected) {
        List<Passenger> passengers = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            passengers.add(passenger("P" + i, false, false, false, false));
        }
        SeatDesk desk = new SeatDesk(new Airline(List.of(GROUNDED), passengers), rulebook);
        Plan plan = null;
        for (Passenger passenger : passengers) {
            plan = desk.planFor(passenger, facts(expected), START);
        }
        return plan;
    }
}
