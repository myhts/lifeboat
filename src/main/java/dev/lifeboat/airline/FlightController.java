package dev.lifeboat.airline;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class FlightController {

    private final Airline airline;

    FlightController(Airline airline) {
        this.airline = airline;
    }

    /** Every flight of the day, in departure order, with how many passengers are booked on it. */
    @GetMapping("/api/flights")
    List<FlightSummary> flights() {
        return airline.flights().stream()
                .map(f -> new FlightSummary(f.number(), f.origin(), f.destination(), f.departure(), f.arrival(),
                        f.seats(), airline.passengersOn(f.number()).size()))
                .toList();
    }

    record FlightSummary(
            String number,
            String origin,
            String destination,
            LocalDateTime departure,
            LocalDateTime arrival,
            int seats,
            int booked) {
    }
}
