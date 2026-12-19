package dev.lifeboat.airline;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** The invented airline, held in memory: its flights and its passengers, each looked up by key. */
public final class Airline {

    private final Map<String, Flight> flightsByNumber;
    private final Map<String, Passenger> passengersById;
    private final Map<String, List<Passenger>> passengersByFlight;

    public Airline(List<Flight> flights, List<Passenger> passengers) {
        this.flightsByNumber = flights.stream()
                .collect(Collectors.toMap(Flight::number, Function.identity(), (a, b) -> {
                    throw new IllegalArgumentException("two flights numbered " + a.number());
                }, LinkedHashMap::new));
        this.passengersById = passengers.stream()
                .collect(Collectors.toMap(Passenger::id, Function.identity(), (a, b) -> {
                    throw new IllegalArgumentException("two passengers with id " + a.id());
                }, LinkedHashMap::new));
        this.passengersByFlight = passengers.stream()
                .collect(Collectors.groupingBy(Passenger::flightNumber, Collectors.toUnmodifiableList()));
    }

    /** Every flight, in departure order. */
    public List<Flight> flights() {
        return List.copyOf(flightsByNumber.values());
    }

    public Optional<Flight> flight(String number) {
        return Optional.ofNullable(flightsByNumber.get(number));
    }

    public List<Passenger> passengers() {
        return List.copyOf(passengersById.values());
    }

    public Optional<Passenger> passenger(String id) {
        return Optional.ofNullable(passengersById.get(id));
    }

    public List<Passenger> passengersOn(String flightNumber) {
        return passengersByFlight.getOrDefault(flightNumber, List.of());
    }
}
