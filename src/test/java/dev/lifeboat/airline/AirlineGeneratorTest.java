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

    // Ofcom's ranges kept for TV and radio drama, written out here on their own so a typo in the generator's list
    // can't pass: mobile 07700 900xxx, London 020 7946 0xxx, and the ten geographic 01x1 496 0xxx ranges.
    private static final String DRAMA_PHONE_NUMBER =
            "\\+44 7700 900\\d{3}|\\+44 20 7946 0\\d{3}|\\+44 1(13|14|15|16|17|18|21|31|41|51|61) 496 0\\d{3}";

    @Test
    void everyPassengerHasADramaPhoneNumberAndAFlightThatExists() {
        Airline airline = AirlineGenerator.generate(SEED);

        assertThat(airline.passengers()).allSatisfy(passenger -> {
            assertThat(passenger.phone()).matches(DRAMA_PHONE_NUMBER);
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
