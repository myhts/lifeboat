package dev.lifeboat.seatdesk;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.rules.Rulebook;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Plain code: ranks passengers from records only (ADR 0003), and holds one seat per passenger from later flights
 * and invented seats on other airlines. It never writes anything but its own SeatBook.
 */
public final class SeatDesk {

    private record Partner(String name, String code) {
    }

    private static final List<Partner> PARTNERS = List.of(
            new Partner("Northwind Air", "NW"),
            new Partner("Alba Air", "AL"),
            new Partner("Solair", "SO"));

    private final Airline airline;
    private final Rulebook rulebook;
    private final SeatBook seatBook = new SeatBook();

    public SeatDesk(Airline airline, Rulebook rulebook) {
        this.airline = airline;
        this.rulebook = rulebook;
    }

    public SeatBook seatBook() {
        return seatBook;
    }

    /** Forgets every held seat for a fresh run. */
    public void reset() {
        seatBook.clear();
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
            return new Plan(passenger.id(), Plan.Action.COME, existing.get(), nextUpdateAt);
        }
        Flight flight = airline.flight(passenger.flightNumber()).orElseThrow();
        Optional<Seat> seat = findSeat(flight);
        if (seat.isPresent() && seatBook.hold(seat.get(), passenger.id())) {
            return new Plan(passenger.id(), Plan.Action.COME, seat.get(), nextUpdateAt);
        }
        Plan.Action action = facts.expectedLength().compareTo(rulebook.waitAtHomeBelow()) >= 0
                ? Plan.Action.CANCELLED
                : Plan.Action.WAIT_AT_HOME;
        return new Plan(passenger.id(), action, null, nextUpdateAt);
    }

    private Optional<Seat> findSeat(Flight grounded) {
        for (Flight later : airline.flights()) {
            boolean sameRoute = later.origin().equals(grounded.origin())
                    && later.destination().equals(grounded.destination())
                    && later.departure().isAfter(grounded.departure());
            int spare = later.seats() - airline.passengersOn(later.number()).size()
                    - seatBook.heldOnFlight(later.number());
            if (sameRoute && spare > 0) {
                int number = later.seats() - spare + 1;
                Seat seat = new Seat(later.number() + "-" + number, "ZZ", later.number(),
                        later.destination(), later.departure());
                if (!seatBook.isHeld(seat.id())) {
                    return Optional.of(seat);
                }
            }
        }
        for (Partner partner : PARTNERS) {
            for (int wave = 1; wave <= 3; wave++) {
                LocalDateTime departure = grounded.departure().plusHours(2L * wave);
                String id = partner.code() + "-" + grounded.destination() + "-" + wave;
                if (!seatBook.isHeld(id)) {
                    return Optional.of(new Seat(id, partner.name(),
                            partner.code() + (200 + wave), grounded.destination(), departure));
                }
            }
        }
        return Optional.empty();
    }
}
