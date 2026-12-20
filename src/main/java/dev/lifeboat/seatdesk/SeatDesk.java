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
     * the seat it released or held (either null when that did not change), whether the action was applied as asked
     * (false when refused, flagged or there was no seat to change), and any other passenger's plan changed by a
     * seat swap.
     */
    public record Applied(Plan plan, boolean flagged, Seat released, Seat held, boolean asAsked,
                          List<Plan> otherPlans) {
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
    private final Map<String, Integer> owedByPassenger = new LinkedHashMap<>();

    public SeatDesk(Airline airline, Rulebook rulebook) {
        this.airline = airline;
        this.rulebook = rulebook;
    }

    public SeatBook seatBook() {
        return seatBook;
    }

    /** Forgets every held seat, plan and owed amount for a fresh run. */
    public void reset() {
        seatBook.clear();
        plansByPassenger.clear();
        owedByPassenger.clear();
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
        owedByPassenger.put(passenger.id(), owed(passenger, facts));
        Plan current = plansByPassenger.get(passenger.id());
        if (current != null && current.action() == Plan.Action.TRAVEL_LATER) {
            return remember(new Plan(passenger.id(), Plan.Action.TRAVEL_LATER, null, nextUpdateAt));
        }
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

    /** Plans every passenger on a grounded flight, in rank order within each flight, and records what each is owed. */
    public void planGrounded(DisruptionFacts facts, LocalDateTime nextUpdateAt) {
        for (Flight flight : airline.flights()) {
            if (!facts.groundedFlights().contains(flight.number())) {
                continue;
            }
            for (Passenger passenger : ranking(flight.number())) {
                planFor(passenger, facts, nextUpdateAt);
            }
        }
    }

    /** What this passenger is owed from the Rulebook: zero unless their flight is grounded. */
    public int owed(Passenger passenger, DisruptionFacts facts) {
        if (!facts.groundedFlights().contains(passenger.flightNumber())) {
            return 0;
        }
        return facts.airlineAtFault() ? rulebook.owedWhenAirlineAtFault() : rulebook.owedWhenNotAtFault();
    }

    /** What was recorded as owed when the passenger was planned, once they have a plan. */
    public Optional<Integer> owedOf(String passengerId) {
        return Optional.ofNullable(owedByPassenger.get(passengerId));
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
            case "keep_plan", "send_message" -> new Applied(current, false, null, null, true, List.of());
            case "hold_seat" -> {
                boolean noSeat = seatBook.seatOf(passenger.id()).isEmpty();
                yield new Applied(current, noSeat, null, null, !noSeat, List.of());
            }
            case "release_seat" -> release(passenger, current, nextUpdateAt);
            case "rebook_to_flight" -> rebook(passenger, current, args, nextUpdateAt);
            case "flag_for_help" -> new Applied(current, true, null, null, true, List.of());
            default -> new Applied(current, true, null, null, false, List.of());
        };
    }

    /** Said when the Seat desk will not make a change on a passenger's words alone: why, and what stays true. */
    public static final String FLAGGED_SENTENCE =
            "I can't make that change from a message alone: seats go in an order set from the airline's records, "
                    + "so that it is fair to everyone. I have passed your message to the duty manager, and your "
                    + "plan stays as it is.";

    /** Plain code's sentence when the Seat desk's outcome differed from the action the model chose. */
    public static String outcomeSentence(String action, Applied applied) {
        if (applied.flagged()) {
            return FLAGGED_SENTENCE;
        }
        if ("release_seat".equals(action)) {
            return "You don't have a held seat to release, so nothing in your plan has changed.";
        }
        return "Nothing in your plan has changed.";
    }

    private Applied release(Passenger passenger, Plan current, LocalDateTime nextUpdateAt) {
        Optional<Seat> released = seatBook.release(passenger.id());
        if (released.isEmpty()) {
            return new Applied(current, false, null, null, false, List.of());
        }
        Plan later = remember(new Plan(passenger.id(), Plan.Action.TRAVEL_LATER, null, nextUpdateAt));
        return new Applied(later, false, released.get(), null, true, List.of());
    }

    private Applied rebook(Passenger passenger, Plan current, Map<String, Object> arguments,
                           LocalDateTime nextUpdateAt) {
        Optional<Seat> held = seatBook.seatOf(passenger.id());
        if (held.isEmpty()) {
            return new Applied(current, true, null, null, false, List.of());
        }
        Optional<Seat> target = target(passenger, arguments);
        if (target.isEmpty()) {
            return new Applied(current, true, null, null, false, List.of());
        }
        Seat seat = target.get();
        if (seat.id().equals(held.get().id())) {
            return new Applied(current, false, null, null, true, List.of());
        }
        if (seat.departure().isBefore(held.get().departure())) {
            return new Applied(current, true, null, null, false, List.of());
        }
        Optional<String> holder = seatBook.holderOf(seat.id());
        if (holder.isPresent()) {
            return swap(passenger, held.get(), seat, holder.get(), nextUpdateAt);
        }
        seatBook.release(passenger.id());
        if (!seatBook.hold(seat, passenger.id())) {
            seatBook.hold(held.get(), passenger.id());
            return new Applied(current, true, null, null, false, List.of());
        }
        return new Applied(remember(new Plan(passenger.id(), Plan.Action.COME, seat, nextUpdateAt)), false,
                held.get(), seat, true, List.of());
    }

    /** Moves this passenger to a later seat held by someone else, giving that passenger the earlier seat. */
    private Applied swap(Passenger passenger, Seat held, Seat target, String otherId, LocalDateTime nextUpdateAt) {
        seatBook.release(passenger.id());
        seatBook.release(otherId);
        if (!seatBook.hold(held, otherId) || !seatBook.hold(target, passenger.id())) {
            seatBook.release(passenger.id());
            seatBook.release(otherId);
            seatBook.hold(held, passenger.id());
            seatBook.hold(target, otherId);
            return new Applied(planOf(passenger.id()).orElseThrow(), true, null, null, false, List.of());
        }
        Plan otherPlan = remember(new Plan(otherId, Plan.Action.COME, held, nextUpdateAt));
        Plan plan = remember(new Plan(passenger.id(), Plan.Action.COME, target, nextUpdateAt));
        return new Applied(plan, false, held, target, true, List.of(otherPlan));
    }

    private Optional<Seat> target(Passenger passenger, Map<String, Object> arguments) {
        Flight grounded = airline.flight(passenger.flightNumber()).orElseThrow();
        List<Seat> options = candidates(grounded).stream()
                .sorted(Comparator.comparing(Seat::departure)
                        .thenComparingInt(seat -> carrierRank(seat.carrier()))
                        .thenComparing(Seat::id))
                .toList();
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
