package dev.lifeboat.investigator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.facts.DisruptionFacts;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FactsSentenceTest {

    @Test
    void wholeHoursAndTwoFlights() {
        DisruptionFacts facts = new DisruptionFacts(Set.of("ZZ135", "ZZ119"), Duration.ofHours(5),
                DisruptionFacts.Confidence.LOW, false, false, false);

        assertThat(FactsSentence.of(facts)).isEqualTo(
                "The disruption is expected to last about 5 hours (low confidence), with grounded flights "
                        + "ZZ119, ZZ135, other airlines not affected, our own systems not working, "
                        + "and the airline not at fault.");
    }

    @Test
    void minutesAndAllTheOtherAnswersTrue() {
        DisruptionFacts facts = new DisruptionFacts(Set.of("ZZ101"), Duration.ofMinutes(90),
                DisruptionFacts.Confidence.HIGH, true, true, true);

        assertThat(FactsSentence.of(facts)).isEqualTo(
                "The disruption is expected to last about 90 minutes (high confidence), with grounded flights "
                        + "ZZ101, other airlines affected, our own systems working, and the airline at fault.");
    }

    @Test
    void noGroundedFlightsAndUnknownConfidence() {
        DisruptionFacts facts = new DisruptionFacts(Set.of(), Duration.ofMinutes(240),
                DisruptionFacts.Confidence.UNKNOWN, false, true, false);

        assertThat(FactsSentence.of(facts)).isEqualTo(
                "The disruption is expected to last about 4 hours (unknown confidence), with no flights grounded, "
                        + "other airlines not affected, our own systems working, and the airline not at fault.");
    }
}
