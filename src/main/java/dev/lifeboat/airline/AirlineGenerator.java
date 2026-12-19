package dev.lifeboat.airline;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Makes the invented airline from a seed: the same seed always gives the same airline.
 *
 * <p>The network is one hub and fifteen destinations. Each destination gets two rotations a day, out and back, so
 * the day has 60 flights and every route has a last flight of the day.
 */
public final class AirlineGenerator {

    static final LocalDate SERVICE_DAY = LocalDate.of(2027, 3, 1);
    static final int PASSENGERS = 9_000;

    private static final String HUB = "MAN";
    private static final List<String> DESTINATIONS = List.of(
            "DUB", "AMS", "CDG", "FRA", "MAD", "BCN", "LIS", "FCO", "ZRH", "VIE", "CPH", "OSL", "PRG", "ATH", "EDI");
    private static final int ROTATIONS_PER_DESTINATION = 2;
    private static final int TURNAROUND_MINUTES = 45;
    private static final List<Integer> SEAT_COUNTS = List.of(180, 186, 220);

    private static final List<String> FIRST_NAMES = List.of(
            "Asha", "Ben", "Chen", "Dara", "Elif", "Femi", "Greta", "Hugo", "Ines", "Jonas",
            "Kofi", "Lena", "Mateo", "Nia", "Omar", "Priya", "Quinn", "Rosa", "Sami", "Tova");
    private static final List<String> LAST_NAMES = List.of(
            "Abbott", "Bianchi", "Costa", "Dahl", "Evans", "Fischer", "Garcia", "Haddad", "Ito", "Jansen",
            "Kowalski", "Lindqvist", "Moreau", "Nakamura", "Okafor", "Petrov", "Quigley", "Rossi", "Silva", "Varga");

    // Ofcom keeps these UK ranges for TV and radio drama, so no generated number can reach a real person.
    // Each prefix is followed by three digits: 1,000 numbers per range, 13,000 in all.
    private static final List<String> DRAMA_PHONE_PREFIXES = List.of(
            "+44 7700 900", "+44 20 7946 0", "+44 113 496 0", "+44 114 496 0", "+44 115 496 0", "+44 116 496 0",
            "+44 117 496 0", "+44 118 496 0", "+44 121 496 0", "+44 131 496 0", "+44 141 496 0", "+44 151 496 0",
            "+44 161 496 0");

    // How often each ranking factor is set. Sample values, not taken from any airline.
    private static final double AT_AIRPORT = 0.08;
    private static final double ONWARD_CONNECTION = 0.15;
    private static final double CHILD_ALONE = 0.01;
    private static final double MEDICAL_OR_MOBILITY_NEED = 0.04;

    private AirlineGenerator() {
    }

    public static Airline generate(long seed) {
        Random random = new Random(seed);
        List<Flight> flights = flights(random);
        List<Passenger> passengers = passengers(flights, random);
        return new Airline(flights, passengers);
    }

    private static List<Flight> flights(Random random) {
        List<Flight> flights = new ArrayList<>();
        int number = 101;
        for (int d = 0; d < DESTINATIONS.size(); d++) {
            String destination = DESTINATIONS.get(d);
            int blockMinutes = 60 + 5 * random.nextInt(31);        // 1 h to 3 h 30
            for (int rotation = 0; rotation < ROTATIONS_PER_DESTINATION; rotation++) {
                // first rotation leaves the hub 06:00-09:55, the second 13:00-16:55
                LocalTime leaves = LocalTime.of(6 + rotation * 7, 0).plusMinutes(5L * random.nextInt(48));
                LocalDateTime out = SERVICE_DAY.atTime(leaves);
                LocalDateTime outArrives = out.plusMinutes(blockMinutes);
                LocalDateTime back = outArrives.plusMinutes(TURNAROUND_MINUTES);
                boolean last = rotation == ROTATIONS_PER_DESTINATION - 1;
                flights.add(new Flight("ZZ" + number++, HUB, destination, out, outArrives, seats(random), last));
                flights.add(new Flight("ZZ" + number++, destination, HUB, back, back.plusMinutes(blockMinutes),
                        seats(random), last));
            }
        }
        flights.sort(Comparator.comparing(Flight::departure).thenComparing(Flight::number));
        return flights;
    }

    private static int seats(Random random) {
        return SEAT_COUNTS.get(random.nextInt(SEAT_COUNTS.size()));
    }

    private static String phone(int passengerIndex) {
        return DRAMA_PHONE_PREFIXES.get(passengerIndex / 1_000) + "%03d".formatted(passengerIndex % 1_000);
    }

    /** Books each passenger on a random flight that still has a free seat. */
    private static List<Passenger> passengers(List<Flight> flights, Random random) {
        int[] booked = new int[flights.size()];
        List<Passenger> passengers = new ArrayList<>(PASSENGERS);
        for (int i = 0; i < PASSENGERS; i++) {
            int f;
            do {
                f = random.nextInt(flights.size());
            } while (booked[f] == flights.get(f).seats());
            booked[f]++;
            String name = FIRST_NAMES.get(random.nextInt(FIRST_NAMES.size())) + " "
                    + LAST_NAMES.get(random.nextInt(LAST_NAMES.size()));
            passengers.add(new Passenger(
                    "P%05d".formatted(i + 1),
                    name,
                    phone(i),
                    flights.get(f).number(),
                    random.nextDouble() < AT_AIRPORT,
                    random.nextDouble() < ONWARD_CONNECTION,
                    random.nextDouble() < CHILD_ALONE,
                    random.nextDouble() < MEDICAL_OR_MOBILITY_NEED));
        }
        return passengers;
    }
}
