package dev.lifeboat.scoreboard;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.SeatDesk;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One Simulator, two policies (ADR 0007): with Lifeboat uses the Seat desk's plans for this run; without applies
 * the baseline (public notice three hours in; rebooking starts when systems return, after six hours). Both use
 * {@link LeavingHomeRule} for when a passenger leaves home. No model calls.
 */
public final class Simulator {

    /** The two scoreboard numbers for one side. */
    public record Numbers(int travelledForNothing, int noOutcomeAfterSixHours) {
    }

    /** What changed since the last update: one small state code per changed passenger, and both numbers. */
    public record Result(List<int[]> withChanges, List<int[]> withoutChanges,
                         Numbers withNumbers, Numbers withoutNumbers, boolean changed) {
    }

    private final Airline airline;
    private final List<Passenger> passengers;
    private final LocalDateTime start;
    private final SeatDesk baselineDesk;
    private final int[] withCodes;
    private final int[] withoutCodes;
    private final Set<String> withTravelled = new HashSet<>();
    private final Set<String> withoutTravelled = new HashSet<>();
    private Integer withNoOutcomeAtSix;
    private Integer withoutNoOutcomeAtSix;
    private boolean baselineAssigned;
    private Numbers lastWith = new Numbers(0, 0);
    private Numbers lastWithout = new Numbers(0, 0);

    public Simulator(Airline airline, Rulebook rulebook, LocalDateTime start) {
        this.airline = airline;
        this.passengers = airline.passengers();
        this.start = start;
        this.baselineDesk = new SeatDesk(airline, rulebook);
        this.withCodes = new int[passengers.size()];
        this.withoutCodes = new int[passengers.size()];
    }

    /** Forgets both runs for a fresh replay. */
    public void reset() {
        baselineDesk.reset();
        java.util.Arrays.fill(withCodes, PassengerState.AT_HOME.code());
        java.util.Arrays.fill(withoutCodes, PassengerState.AT_HOME.code());
        withTravelled.clear();
        withoutTravelled.clear();
        withNoOutcomeAtSix = null;
        withoutNoOutcomeAtSix = null;
        baselineAssigned = false;
        lastWith = new Numbers(0, 0);
        lastWithout = new Numbers(0, 0);
    }

    /**
     * Recomputes both sides at scenario time {@code now}. The with-Lifeboat side reads the Seat desk's plans for
     * this run; the without side rebooks in booking order once the systems return, strictly after six hours.
     */
    public Result update(LocalDateTime now, DisruptionFacts facts, SeatDesk withDesk) {
        DisruptionFacts f = facts == null ? DisruptionFacts.none() : facts;
        LocalDateTime noticeAt = start.plusHours(3);
        LocalDateTime sixHoursAt = start.plusHours(6);
        int grounded = groundedCount(f);

        // The six-hour mark is checked before baseline rebooking starts: rebooking starts when systems return.
        if (withNoOutcomeAtSix == null && !now.isBefore(sixHoursAt)) {
            withNoOutcomeAtSix = countGroundedWithoutSeat(f, withDesk);
            withoutNoOutcomeAtSix = grounded;
        }
        if (!baselineAssigned && f.ownSystemsWorking() && now.isAfter(sixHoursAt)) {
            for (Passenger passenger : passengers) {
                if (f.groundedFlights().contains(passenger.flightNumber())) {
                    baselineDesk.planFor(passenger, f, null);
                }
            }
            baselineAssigned = true;
        }

        int[] nextWith = new int[passengers.size()];
        int[] nextWithout = new int[passengers.size()];
        for (int i = 0; i < passengers.size(); i++) {
            Passenger passenger = passengers.get(i);
            Flight flight = airline.flight(passenger.flightNumber()).orElseThrow();
            boolean isGrounded = f.groundedFlights().contains(passenger.flightNumber());
            if (!isGrounded) {
                int code = passenger.atAirport() || !now.isBefore(LeavingHomeRule.leaveAt(flight))
                        ? PassengerState.ON_THE_WAY.code()
                        : PassengerState.AT_HOME.code();
                nextWith[i] = code;
                nextWithout[i] = code;
                continue;
            }
            nextWith[i] = lifeboatState(passenger, withDesk).code();
            nextWithout[i] = baselineState(passenger, flight, now, noticeAt).code();
        }

        List<int[]> withChanges = new ArrayList<>();
        List<int[]> withoutChanges = new ArrayList<>();
        for (int i = 0; i < passengers.size(); i++) {
            if (nextWith[i] != withCodes[i]) {
                withChanges.add(new int[]{i, nextWith[i]});
            }
            if (nextWithout[i] != withoutCodes[i]) {
                withoutChanges.add(new int[]{i, nextWithout[i]});
            }
            if (nextWith[i] == PassengerState.AIRPORT_FOR_NOTHING.code()) {
                withTravelled.add(passengers.get(i).id());
            }
            if (nextWithout[i] == PassengerState.AIRPORT_FOR_NOTHING.code()) {
                withoutTravelled.add(passengers.get(i).id());
            }
        }
        System.arraycopy(nextWith, 0, withCodes, 0, nextWith.length);
        System.arraycopy(nextWithout, 0, withoutCodes, 0, nextWithout.length);

        Numbers withNumbers = new Numbers(withTravelled.size(),
                withNoOutcomeAtSix != null ? withNoOutcomeAtSix : countGroundedWithoutSeat(f, withDesk));
        Numbers withoutNumbers = new Numbers(withoutTravelled.size(),
                withoutNoOutcomeAtSix != null ? withoutNoOutcomeAtSix : grounded);
        boolean changed = !withChanges.isEmpty() || !withoutChanges.isEmpty()
                || !withNumbers.equals(lastWith) || !withoutNumbers.equals(lastWithout);
        lastWith = withNumbers;
        lastWithout = withoutNumbers;
        return new Result(List.copyOf(withChanges), List.copyOf(withoutChanges),
                withNumbers, withoutNumbers, changed);
    }

    public List<Integer> withCodes() {
        return codes(withCodes);
    }

    public List<Integer> withoutCodes() {
        return codes(withoutCodes);
    }

    public Numbers withNumbers() {
        return lastWith;
    }

    public Numbers withoutNumbers() {
        return lastWithout;
    }

    private static List<Integer> codes(int[] array) {
        List<Integer> list = new ArrayList<>(array.length);
        for (int code : array) {
            list.add(code);
        }
        return List.copyOf(list);
    }

    private PassengerState lifeboatState(Passenger passenger, SeatDesk withDesk) {
        if (hasSeat(withDesk, passenger.id())) {
            return PassengerState.REBOOKED;
        }
        return passenger.atAirport() ? PassengerState.AIRPORT_FOR_NOTHING : PassengerState.AT_HOME;
    }

    private PassengerState baselineState(Passenger passenger, Flight flight, LocalDateTime now,
                                         LocalDateTime noticeAt) {
        if (hasSeat(baselineDesk, passenger.id())) {
            return PassengerState.REBOOKED;
        }
        if (passenger.atAirport()) {
            return PassengerState.AIRPORT_FOR_NOTHING;
        }
        LocalDateTime leaveAt = LeavingHomeRule.leaveAt(flight);
        // The public notice goes out at three hours; a passenger whose leave time is after it stays home.
        if (!leaveAt.isAfter(noticeAt) && !now.isBefore(leaveAt)) {
            return PassengerState.AIRPORT_FOR_NOTHING;
        }
        return PassengerState.AT_HOME;
    }

    private static boolean hasSeat(SeatDesk desk, String passengerId) {
        return desk != null && desk.planOf(passengerId)
                .filter(plan -> plan.action() == Plan.Action.COME && plan.seat() != null)
                .isPresent();
    }

    private int groundedCount(DisruptionFacts facts) {
        int count = 0;
        for (Passenger passenger : passengers) {
            if (facts.groundedFlights().contains(passenger.flightNumber())) {
                count++;
            }
        }
        return count;
    }

    private int countGroundedWithoutSeat(DisruptionFacts facts, SeatDesk withDesk) {
        int count = 0;
        for (Passenger passenger : passengers) {
            if (facts.groundedFlights().contains(passenger.flightNumber())
                    && !hasSeat(withDesk, passenger.id())) {
                count++;
            }
        }
        return count;
    }
}
