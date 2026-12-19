package dev.lifeboat.airline;

/**
 * One invented passenger, booked on one flight. The flags are the ranking factors from the brief; the last one,
 * last flight of the day, belongs to the flight ({@link Flight#lastOfDay()}).
 */
public record Passenger(
        String id,
        String name,
        String phone,
        String flightNumber,
        boolean atAirport,
        boolean onwardConnection,
        boolean childAlone,
        boolean medicalOrMobilityNeed) {
}
