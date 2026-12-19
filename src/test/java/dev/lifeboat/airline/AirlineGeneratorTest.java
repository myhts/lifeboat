package dev.lifeboat.airline;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AirlineGeneratorTest {

    private static final long SEED = 42L;

    @Test
    void makesAboutSixtyFlightsAndNineThousandPassengers() {
        Airline airline = AirlineGenerator.generate(SEED);

        assertThat(airline.flights()).hasSize(60);
        assertThat(airline.passengers()).hasSize(9_000);
    }

    @Test
    void theSameSeedGivesTheSameAirline() {
        Airline first = AirlineGenerator.generate(SEED);
        Airline second = AirlineGenerator.generate(SEED);

        assertThat(second.flights()).isEqualTo(first.flights());
        assertThat(second.passengers()).isEqualTo(first.passengers());
    }

    @Test
    void anotherSeedGivesAnotherAirline() {
        Airline airline = AirlineGenerator.generate(SEED);
        Airline other = AirlineGenerator.generate(SEED + 1);

        assertThat(other.flights()).isNotEqualTo(airline.flights());
        assertThat(other.passengers()).isNotEqualTo(airline.passengers());
    }

    @Test
    void everyPassengerHasAPhoneNumberAndAFlightThatExists() {
        Airline airline = AirlineGenerator.generate(SEED);

        assertThat(airline.passengers()).allSatisfy(passenger -> {
            assertThat(passenger.phone()).matches("\\+44 [0-9 ]{10,}");
            assertThat(airline.flight(passenger.flightNumber())).isPresent();
        });
        assertThat(airline.passengers()).extracting(Passenger::phone).doesNotHaveDuplicates();
    }

    @Test
    void noFlightIsBookedPastItsSeats() {
        Airline airline = AirlineGenerator.generate(SEED);

        assertThat(airline.flights()).allSatisfy(flight ->
                assertThat(airline.passengersOn(flight.number())).hasSizeLessThanOrEqualTo(flight.seats()));
    }
}
