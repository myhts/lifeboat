package dev.lifeboat.seatdesk;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.rules.Rulebook;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Plain code: ranks passengers from records only (ADR 0003), holds one seat per passenger from later flights and
 * invented seats on other airlines, and applies a Caseworker action to one passenger's plan. It never writes
 * anything but its own SeatBook and plans.
 */
public final class SeatDesk {

    /**
     * What the Seat desk did with one Caseworker action: the plan afterwards, whether it went to the duty manager,
     * and the seat it released or held (either null when that did not change).
     */
    public record Applied(Plan plan, boolean flagged, Seat released, Seat held) {
    }

    private record Partner(String name, String code) {
    }

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("H:mm");
    private static final List<Partner> PARTNERS = List.of(
            new Partner("Northwind Air", "NW"),
            new Partner("Alba Air", "AL"),
            new Partner("Solair", "SO"));

    private final Airline airline;
    private final Rulebook rulebook;
    private final SeatBook seatBook = new SeatBook();
    private final Map<String, Plan> plansByPassenger = new LinkedHashMap<>();

    public SeatDesk(Airline airline, Rulebook rulebook) {
        this.airline = airline;
        this.rulebook = rulebook;
    }

    public SeatBook seatBook() {
        return seatBook;
    }

    /** Forgets every held seat and plan for a fresh run. */
    public void reset() {
        seatBook.clear();
        plansByPassenger.clear();
    }

    /** Rank from records: at the airport, onward connection, child alone, medical need, last flight of the day. */
    public List<Passenger> ranking(String flightNumber) {
        Flight flight = airline.flight(flightNumber).orElseThrow();
        return airline.passengersOn(flightNumber).stream()
                .sorted(Comparator.comparingInt((Passenger p) -> score(p, flight)).reversed()
                        .thenComparing(Passenger::id))
                .toList();
    }

    public Optional<Passenger> topRanked(String flightNumber) {
        return ranking(flightNumber).stream().findFirst();
    }

    static int score(Passenger passenger, Flight flight) {
        int score = 0;
        if (passenger.atAirport()) {
            score += 16;
        }
        if (passenger.onwardConnection()) {
            score += 8;
        }
        if (passenger.childAlone()) {
            score += 4;
        }
        if (passenger.medicalOrMobilityNeed()) {
            score += 2;
        }
        if (flight.lastOfDay()) {
            score += 1;
        }
        return score;
    }

    /** Works out one grounded passenger's plan and holds a seat for them when one is free. */
    public Plan planFor(Passenger passenger, DisruptionFacts facts, LocalDateTime nextUpdateAt) {
        Optional<Seat> existing = seatBook.seatOf(passenger.id());
        if (existing.isPresent()) {
            return remember(new Plan(passenger.id(), Plan.Action.COME, existing.get(), nextUpdateAt));
        }
        Flight flight = airline.flight(passenger.flightNumber()).orElseThrow();
        Optional<Seat> seat = findSeat(flight);
        if (seat.isPresent() && seatBook.hold(seat.get(), passenger.id())) {
            return remember(new Plan(passenger.id(), Plan.Action.COME, seat.get(), nextUpdateAt));
        }
        return remember(noSeatPlan(passenger, facts, nextUpdateAt));
    }

    /** The passenger's current plan, once one has been worked out. */
    public Optional<Plan> planOf(String passengerId) {
        return Optional.ofNullable(plansByPassenger.get(passengerId));
    }

    /** The seats the Seat desk can offer this passenger, in departure order: free ones plus their own held seat. */
    public List<Seat> options(Passenger passenger) {
        Flight grounded = airline.flight(passenger.flightNumber()).orElseThrow();
        String own = seatBook.seatOf(passenger.id()).map(Seat::id).orElse(null);
        return candidates(grounded).stream()
                .filter(seat -> !seatBook.isHeld(seat.id()) || seat.id().equals(own))
                .sorted(Comparator.comparing(Seat::departure)
                        .thenComparingInt(seat -> carrierRank(seat.carrier()))
                        .thenComparing(Seat::id))
                .toList();
    }

    /** Applies one Caseworker action name and its arguments to one passenger's plan; words never move a passenger forward. */
    public Applied apply(Passenger passenger, String action, Map<String, Object> arguments,
                         DisruptionFacts facts, LocalDateTime nextUpdateAt) {
        Plan current = planOf(passenger.id())
                .orElseGet(() -> planFor(passenger, facts, nextUpdateAt));
        Map<String, Object> args = arguments == null ? Map.of() : arguments;
        return switch (action) {
            case "keep_plan", "send_message" -> new Applied(current, false, null, null);
            case "hold_seat" -> new Applied(current, seatBook.seatOf(passenger.id()).isEmpty(), null, null);
            case "release_seat" -> release(passenger, current, facts, nextUpdateAt);
            case "rebook_to_flight" -> rebook(passenger, current, args, nextUpdateAt);
            default -> new Applied(current, true, null, null);
        };
    }

    private Applied release(Passenger passenger, Plan current, DisruptionFacts facts, LocalDateTime nextUpdateAt) {
        Optional<Seat> released = seatBook.release(passenger.id());
        if (released.isEmpty()) {
            return new Applied(current, false, null, null);
        }
        return new Applied(remember(noSeatPlan(passenger, facts, nextUpdateAt)), false, released.get(), null);
    }

    private Applied rebook(Passenger passenger, Plan current, Map<String, Object> arguments,
                           LocalDateTime nextUpdateAt) {
        Optional<Seat> held = seatBook.seatOf(passenger.id());
        if (held.isEmpty()) {
            return new Applied(current, true, null, null);
        }
        Optional<Seat> target = target(passenger, arguments);
        if (target.isEmpty()) {
            return new Applied(current, true, null, null);
        }
        Seat seat = target.get();
        if (seat.id().equals(held.get().id())) {
            return new Applied(current, false, null, null);
        }
        if (seat.departure().isBefore(held.get().departure())) {
            return new Applied(current, true, null, null);
        }
        seatBook.release(passenger.id());
        if (!seatBook.hold(seat, passenger.id())) {
            seatBook.hold(held.get(), passenger.id());
            return new Applied(current, true, null, null);
        }
        return new Applied(remember(new Plan(passenger.id(), Plan.Action.COME, seat, nextUpdateAt)), false,
                held.get(), seat);
    }

    private Optional<Seat> target(Passenger passenger, Map<String, Object> arguments) {
        List<Seat> options = options(passenger);
        if (arguments.get("seatId") instanceof String seatId) {
            return options.stream().filter(seat -> seat.id().equals(seatId)).findFirst();
        }
        if (arguments.get("after") instanceof String after) {
            LocalTime earliest;
            try {
                earliest = LocalTime.parse(after, TIME);
            } catch (DateTimeParseException e) {
                return Optional.empty();
            }
            return options.stream()
                    .filter(seat -> !seat.departure().toLocalTime().isBefore(earliest))
                    .findFirst();
        }
        return Optional.empty();
    }

    private Plan noSeatPlan(Passenger passenger, DisruptionFacts facts, LocalDateTime nextUpdateAt) {
        Plan.Action action = facts.expectedLength().compareTo(rulebook.waitAtHomeBelow()) >= 0
                ? Plan.Action.CANCELLED
                : Plan.Action.WAIT_AT_HOME;
        return new Plan(passenger.id(), action, null, nextUpdateAt);
    }

    private Plan remember(Plan plan) {
        plansByPassenger.put(plan.passengerId(), plan);
        return plan;
    }

    private Optional<Seat> findSeat(Flight grounded) {
        return candidates(grounded).stream()
                .filter(seat -> !seatBook.isHeld(seat.id()))
                .findFirst();
    }

    /** Every seat the Seat desk could offer on this route, in preference order: our later flights, then partners. */
    private List<Seat> candidates(Flight grounded) {
        List<Seat> candidates = new ArrayList<>();
        for (Flight later : airline.flights()) {
            boolean sameRoute = later.origin().equals(grounded.origin())
                    && later.destination().equals(grounded.destination())
                    && later.departure().isAfter(grounded.departure());
            int spare = later.seats() - airline.passengersOn(later.number()).size()
                    - seatBook.heldOnFlight(later.number());
            if (sameRoute && spare > 0) {
                int number = later.seats() - spare + 1;
                candidates.add(new Seat(later.number() + "-" + number, "ZZ", later.number(),
                        later.destination(), later.departure()));
            }
        }
        for (Partner partner : PARTNERS) {
            for (int wave = 1; wave <= 3; wave++) {
                LocalDateTime departure = grounded.departure().plusHours(2L * wave);
                String id = partner.code() + "-" + grounded.destination() + "-" + wave;
                candidates.add(new Seat(id, partner.name(), partner.code() + (200 + wave),
                        grounded.destination(), departure));
            }
        }
        return candidates;
    }

    private static int carrierRank(String carrier) {
        if ("ZZ".equals(carrier)) {
            return 0;
        }
        for (int i = 0; i < PARTNERS.size(); i++) {
            if (PARTNERS.get(i).name().equals(carrier)) {
                return i + 1;
            }
        }
        return PARTNERS.size() + 1;
    }
}
