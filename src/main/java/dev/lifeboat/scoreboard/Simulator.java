package dev.lifeboat.scoreboard;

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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One Simulator, two policies (ADR 0007), over the passengers on grounded flights only, grouped by flight.
 * With Lifeboat uses the Seat desk's plans for this run; without applies the baseline (public notice three hours
 * in; rebooking starts when systems return, strictly after six hours, in booking order). Both use
 * {@link LeavingHomeRule} for when a passenger leaves home. No model calls.
 */
public final class Simulator {

    /** One flight's block of dots: where it starts in the state-code list and how many passengers it has. */
    public record Group(String flightNumber, int start, int count) {
    }

    /** The scoreboard numbers for one side; null means the scenario time they describe has not passed yet. */
    public record Numbers(Integer travelledForNothing, Integer toldMinutes, Integer seatsFound,
                           int affectedTotal) {
        static Numbers empty() {
            return new Numbers(null, null, null, 0);
        }
    }

    /** What changed since the last update: changed state codes, both numbers, and the flight groups. */
    public record Result(List<int[]> withChanges, List<int[]> withoutChanges,
                         Numbers withNumbers, Numbers withoutNumbers, List<Group> groups, boolean changed) {
    }

    private final Airline airline;
    private final LocalDateTime start;
    private final SeatDesk baselineDesk;
    private List<String> affectedIds = List.of();
    private Map<String, Integer> indexById = Map.of();
    private List<Group> groups = List.of();
    private int[] withCodes = new int[0];
    private int[] withoutCodes = new int[0];
    private final Set<String> withTravelled = new HashSet<>();
    private final Set<String> withoutTravelled = new HashSet<>();
    private LocalDateTime toldAt;
    private boolean baselineAssigned;
    private Numbers lastWith = Numbers.empty();
    private Numbers lastWithout = Numbers.empty();

    public Simulator(Airline airline, Rulebook rulebook, LocalDateTime start) {
        this.airline = airline;
        this.start = start;
        this.baselineDesk = new SeatDesk(airline, rulebook);
    }

    /** Forgets both runs for a fresh replay. */
    public void reset() {
        baselineDesk.reset();
        affectedIds = List.of();
        indexById = Map.of();
        groups = List.of();
        withCodes = new int[0];
        withoutCodes = new int[0];
        withTravelled.clear();
        withoutTravelled.clear();
        toldAt = null;
        baselineAssigned = false;
        lastWith = Numbers.empty();
        lastWithout = Numbers.empty();
    }

    /** The scenario time the last affected passenger was told, taken from the logged passengers.told event. */
    public void markTold(LocalDateTime at) {
        if (toldAt == null) {
            toldAt = at;
        }
    }

    /**
     * Recomputes both sides at scenario time {@code now}. The with-Lifeboat side reads the Seat desk's plans for
     * this run; the without side rebooks in booking order once the systems return, strictly after six hours.
     */
    public Result update(LocalDateTime now, DisruptionFacts facts, SeatDesk withDesk) {
        DisruptionFacts f = facts == null ? DisruptionFacts.none() : facts;
        LocalDateTime noticeAt = start.plusHours(3);
        LocalDateTime sixHoursAt = start.plusHours(6);

        List<Passenger> affected = new ArrayList<>();
        List<Group> newGroups = new ArrayList<>();
        for (Flight flight : airline.flights()) {
            if (!f.groundedFlights().contains(flight.number())) {
                continue;
            }
            List<Passenger> onFlight = airline.passengersOn(flight.number());
            newGroups.add(new Group(flight.number(), affected.size(), onFlight.size()));
            affected.addAll(onFlight);
        }
        List<String> newIds = affected.stream().map(Passenger::id).toList();
        boolean structureChanged = !newIds.equals(affectedIds);
        if (structureChanged) {
            Map<String, Integer> oldIndex = indexById;
            int[] oldWith = withCodes;
            int[] oldWithout = withoutCodes;
            withCodes = new int[affected.size()];
            withoutCodes = new int[affected.size()];
            for (int i = 0; i < affected.size(); i++) {
                Integer previous = oldIndex.get(newIds.get(i));
                withCodes[i] = previous == null ? PassengerState.AT_HOME.code() : oldWith[previous];
                withoutCodes[i] = previous == null ? PassengerState.AT_HOME.code() : oldWithout[previous];
            }
            affectedIds = newIds;
            Map<String, Integer> index = new LinkedHashMap<>();
            for (int i = 0; i < newIds.size(); i++) {
                index.put(newIds.get(i), i);
            }
            indexById = index;
            groups = newGroups;
            withTravelled.retainAll(newIds);
            withoutTravelled.retainAll(newIds);
        }

        if (!baselineAssigned && f.ownSystemsWorking() && now.isAfter(sixHoursAt)) {
            for (Passenger passenger : affected) {
                baselineDesk.planFor(passenger, f, null);
            }
            baselineAssigned = true;
        }

        int[] nextWith = new int[affected.size()];
        int[] nextWithout = new int[affected.size()];
        for (int i = 0; i < affected.size(); i++) {
            Passenger passenger = affected.get(i);
            Flight flight = airline.flight(passenger.flightNumber()).orElseThrow();
            nextWith[i] = lifeboatState(passenger, withDesk).code();
            nextWithout[i] = baselineState(passenger, flight, now, noticeAt).code();
        }

        List<int[]> withChanges = new ArrayList<>();
        List<int[]> withoutChanges = new ArrayList<>();
        for (int i = 0; i < affected.size(); i++) {
            if (structureChanged || nextWith[i] != withCodes[i]) {
                withChanges.add(new int[]{i, nextWith[i]});
            }
            if (structureChanged || nextWithout[i] != withoutCodes[i]) {
                withoutChanges.add(new int[]{i, nextWithout[i]});
            }
            if (nextWith[i] == PassengerState.AIRPORT_FOR_NOTHING.code()) {
                withTravelled.add(affected.get(i).id());
            }
            if (nextWithout[i] == PassengerState.AIRPORT_FOR_NOTHING.code()) {
                withoutTravelled.add(affected.get(i).id());
            }
        }
        System.arraycopy(nextWith, 0, withCodes, 0, nextWith.length);
        System.arraycopy(nextWithout, 0, withoutCodes, 0, nextWithout.length);

        int total = affected.size();
        Integer withTold = total == 0 || toldAt == null
                ? null : (int) Duration.between(start, toldAt).toMinutes();
        Integer withoutTold = total == 0 || now.isBefore(noticeAt)
                ? null : (int) Duration.between(start, noticeAt).toMinutes();
        Numbers withNumbers = new Numbers(
                total == 0 ? null : withTravelled.size(),
                withTold,
                total == 0 ? null : countSeats(withDesk, affected),
                total);
        Numbers withoutNumbers = new Numbers(
                total == 0 ? null : withoutTravelled.size(),
                withoutTold,
                total == 0 ? null : countSeats(baselineDesk, affected),
                total);
        boolean changed = structureChanged || !withChanges.isEmpty() || !withoutChanges.isEmpty()
                || !withNumbers.equals(lastWith) || !withoutNumbers.equals(lastWithout);
        lastWith = withNumbers;
        lastWithout = withoutNumbers;
        return new Result(List.copyOf(withChanges), List.copyOf(withoutChanges),
                withNumbers, withoutNumbers, List.copyOf(groups), changed);
    }

    public List<Integer> withCodes() {
        return codes(withCodes);
    }

    public List<Integer> withoutCodes() {
        return codes(withoutCodes);
    }

    public List<Group> groups() {
        return List.copyOf(groups);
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

    private static int countSeats(SeatDesk desk, List<Passenger> affected) {
        int count = 0;
        for (Passenger passenger : affected) {
            if (hasSeat(desk, passenger.id())) {
                count++;
            }
        }
        return count;
    }
}
