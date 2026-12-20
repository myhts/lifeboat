package dev.lifeboat.scoreboard;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.SeatDesk;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScoreboardTest {

    private static final LocalDateTime START = LocalDateTime.of(2027, 3, 1, 9, 0);
    private static final Rulebook RULEBOOK = Rulebook.load("/rules/rulebook.yaml");
    private static final Flight GROUNDED = new Flight("ZZ1", "MAN", "DUB",
            LocalDateTime.of(2027, 3, 1, 13, 0), LocalDateTime.of(2027, 3, 1, 14, 0), 10, true);
    private static final Flight FLYING = new Flight("ZZ2", "MAN", "EDI",
            LocalDateTime.of(2027, 3, 1, 18, 0), LocalDateTime.of(2027, 3, 1, 19, 0), 10, true);

    private static DisruptionFacts facts(boolean systemsWorking) {
        return new DisruptionFacts(Set.of("ZZ1"), Duration.ofHours(4),
                DisruptionFacts.Confidence.MEDIUM, false, systemsWorking, false);
    }

    private static List<Passenger> passengers() {
        List<Passenger> passengers = new ArrayList<>();
        passengers.add(new Passenger("P01", "Asha", "+44 7700 900001", "ZZ1", true, false, false, false));
        for (int i = 2; i <= 10; i++) {
            passengers.add(new Passenger("P%02d".formatted(i), "Passenger " + i,
                    "+44 7700 9000" + (10 + i), "ZZ1", false, false, false, false));
        }
        passengers.add(new Passenger("P11", "Flyer", "+44 7700 900011", "ZZ2", false, false, false, false));
        return passengers;
    }

    @Test
    void bothNumbersForBothPoliciesComeFromOneLeavingHomeRule() {
        Airline airline = new Airline(List.of(GROUNDED, FLYING), passengers());
        SeatDesk withDesk = new SeatDesk(airline, RULEBOOK);
        DisruptionFacts facts = facts(false);
        withDesk.planGrounded(facts, null);
        // Nine invented partner seats for ten grounded passengers: P01..P09 get seats, P10 does not.
        assertThat(withDesk.planOf("P09")).map(plan -> plan.action()).contains(Plan.Action.COME);
        assertThat(withDesk.planOf("P10")).map(plan -> plan.action()).contains(Plan.Action.WAIT_AT_HOME);

        Simulator simulator = new Simulator(airline, RULEBOOK, START);

        // 10:00: Lifeboat has already held seats and told everyone; the baseline has not told anyone yet.
        Simulator.Result atTen = simulator.update(LocalDateTime.of(2027, 3, 1, 10, 0), facts, withDesk);
        assertThat(atTen.withNumbers()).isEqualTo(new Simulator.Numbers(0, null, 9, 10));
        assertThat(atTen.withoutNumbers()).isEqualTo(new Simulator.Numbers(1, null, 0, 10));
        assertThat(atTen.groups()).containsExactly(new Simulator.Group("ZZ1", 0, 10));
        assertThat(simulator.withCodes()).containsExactly(3, 3, 3, 3, 3, 3, 3, 3, 3, 0);
        assertThat(simulator.withoutCodes()).containsExactly(2, 0, 0, 0, 0, 0, 0, 0, 0, 0);

        simulator.markTold(LocalDateTime.of(2027, 3, 1, 10, 0));
        Simulator.Result told = simulator.update(LocalDateTime.of(2027, 3, 1, 10, 0), facts, withDesk);
        assertThat(told.withNumbers().toldMinutes()).isEqualTo(60);
        assertThat(told.withChanges()).isEmpty();
        assertThat(told.changed()).isTrue();

        // 11:00: the baseline passengers on the 13:00 flight leave home for a cancelled flight.
        Simulator.Result atEleven = simulator.update(LocalDateTime.of(2027, 3, 1, 11, 0), facts, withDesk);
        assertThat(atEleven.withChanges()).isEmpty();
        assertThat(atEleven.withoutChanges()).hasSize(9);
        assertThat(atEleven.withoutNumbers()).isEqualTo(new Simulator.Numbers(10, null, 0, 10));
        assertThat(atEleven.withNumbers()).isEqualTo(new Simulator.Numbers(0, 60, 9, 10));
        assertThat(simulator.withoutCodes()).containsOnly(2);

        // 12:00, three hours in: the public notice tells everyone on the without side.
        Simulator.Result atTwelve = simulator.update(LocalDateTime.of(2027, 3, 1, 12, 0), facts, withDesk);
        assertThat(atTwelve.withoutNumbers().toldMinutes()).isEqualTo(180);
        assertThat(atTwelve.withoutNumbers().travelledForNothing()).isEqualTo(10);

        // 15:00, six hours in: rebooking starts now, so the baseline has found no seats yet.
        DisruptionFacts working = facts(true);
        Simulator.Result atSixHours = simulator.update(LocalDateTime.of(2027, 3, 1, 15, 0), working, withDesk);
        assertThat(atSixHours.withoutNumbers().seatsFound()).isZero();
        assertThat(atSixHours.withNumbers().seatsFound()).isEqualTo(9);

        // 16:00: the baseline rebooks in booking order; only the ten affected passengers are in the codes.
        Simulator.Result atSixteen = simulator.update(LocalDateTime.of(2027, 3, 1, 16, 0), working, withDesk);
        assertThat(atSixteen.withoutNumbers().seatsFound()).isEqualTo(9);
        assertThat(atSixteen.withoutNumbers().travelledForNothing()).isEqualTo(10);
        assertThat(simulator.withCodes()).containsExactly(3, 3, 3, 3, 3, 3, 3, 3, 3, 0);
        assertThat(simulator.withoutCodes()).containsExactly(3, 3, 3, 3, 3, 3, 3, 3, 3, 2);

        simulator.reset();
        assertThat(simulator.withCodes()).isEmpty();
        assertThat(simulator.groups()).isEmpty();
        assertThat(simulator.withNumbers()).isEqualTo(new Simulator.Numbers(null, null, null, 0));
    }
}
