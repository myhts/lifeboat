package dev.lifeboat.conductor;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.seatdesk.SeatDesk;
import java.util.Optional;

/** Chooses the one demo passenger: the top-ranked passenger on the first flight grounded in replay 1. */
final class DemoSelector {

    private final Airline airline;
    private final SeatDesk seatDesk;

    DemoSelector(Airline airline, SeatDesk seatDesk) {
        this.airline = airline;
        this.seatDesk = seatDesk;
    }

    Optional<Passenger> select(DisruptionFacts facts) {
        return airline.flights().stream()
                .map(Flight::number)
                .filter(facts.groundedFlights()::contains)
                .findFirst()
                .flatMap(seatDesk::topRanked);
    }
}
