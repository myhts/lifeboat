package dev.lifeboat.seatdesk;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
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
    void theWaitAtHomeLineComesFromTheRulebook() {
        assertThat(lastPassengerPlan(new Rulebook(Duration.ofHours(6)), Duration.ofHours(7)).action())
                .isEqualTo(Plan.Action.CANCELLED);
        assertThat(lastPassengerPlan(new Rulebook(Duration.ofHours(8)), Duration.ofHours(7)).action())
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
