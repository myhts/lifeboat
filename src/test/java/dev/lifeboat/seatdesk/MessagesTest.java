package dev.lifeboat.seatdesk;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MessagesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 1, 9, 0);
    private static final LocalDateTime NEXT = NOW.plusMinutes(10);
    private static final Passenger PASSENGER =
            new Passenger("P1", "Asha Abbott", "+44 7700 900001", "ZZ1", true, false, false, false);
    private static final Seat SEAT =
            new Seat("NW-DUB-1", "Northwind Air", "NW101", "DUB", NOW.plusHours(4));
    private static final DisruptionFacts FACTS = new DisruptionFacts(
            Set.of("ZZ1"), Duration.ofHours(6), DisruptionFacts.Confidence.MEDIUM, false, false, false);

    @Test
    void aPlanChangeGivesANewMessageAndNoChangeGivesNone() {
        Messages messages = new Messages();
        Plan come = new Plan("P1", Plan.Action.COME, SEAT, NEXT);

        Optional<Message> first = messages.issue(PASSENGER, come, FACTS, NOW);
        assertThat(first).isPresent();
        assertThat(first.get().text()).contains("Northwind Air").contains("Next update at 09:10");

        Plan samePlanLaterUpdate = new Plan("P1", Plan.Action.COME, SEAT, NEXT.plusMinutes(20));
        assertThat(messages.issue(PASSENGER, samePlanLaterUpdate, FACTS, NEXT)).isEmpty();

        Seat otherSeat = new Seat("AL-DUB-1", "Alba Air", "AL201", "DUB", NOW.plusHours(5));
        Plan differentSeat = new Plan("P1", Plan.Action.COME, otherSeat, NEXT);
        assertThat(messages.issue(PASSENGER, differentSeat, FACTS, NEXT)).map(Message::text).hasValueSatisfying(
                text -> assertThat(text).startsWith("Your seat has changed. We now hold seat AL-DUB-1")
                        .contains("come to the airport"));

        Plan waitAtHome = new Plan("P1", Plan.Action.WAIT_AT_HOME, null, NEXT);
        assertThat(messages.issue(PASSENGER, waitAtHome, FACTS, NEXT)).isPresent();

        Plan cancelled = new Plan("P1", Plan.Action.CANCELLED, null, NEXT);
        assertThat(messages.issue(PASSENGER, cancelled, FACTS, NEXT)).isPresent();
    }

    @Test
    void aChangeInFactsThePassengerCannotSeeGivesNoNewMessage() {
        Messages messages = new Messages();
        Plan come = new Plan("P1", Plan.Action.COME, SEAT, NEXT);

        assertThat(messages.issue(PASSENGER, come, FACTS, NOW)).isPresent();

        DisruptionFacts changedFacts = new DisruptionFacts(
                Set.of("ZZ1"), Duration.ofHours(3), DisruptionFacts.Confidence.HIGH, true, true, true);
        assertThat(messages.issue(PASSENGER, come, changedFacts, NEXT)).isEmpty();
    }

    @Test
    void hasAComeWaitAtHomeCancelledAndTravelLaterTemplate() {
        Messages messages = new Messages();

        String come = messages.issue(PASSENGER,
                new Plan("P1", Plan.Action.COME, SEAT, NEXT), FACTS, NOW).orElseThrow().text();
        String wait = messages.issue(PASSENGER,
                new Plan("P1", Plan.Action.WAIT_AT_HOME, null, NEXT), FACTS, NOW).orElseThrow().text();
        String cancelled = messages.issue(PASSENGER,
                new Plan("P1", Plan.Action.CANCELLED, null, NEXT), FACTS, NOW).orElseThrow().text();
        String later = messages.issue(PASSENGER,
                new Plan("P1", Plan.Action.TRAVEL_LATER, null, NEXT), FACTS, NOW).orElseThrow().text();

        assertThat(come).contains("come to the airport");
        assertThat(wait).contains("wait at home");
        assertThat(cancelled).contains("cancelled");
        assertThat(cancelled).contains("Next update at 09:10");
        assertThat(come).startsWith("We're sorry").contains("reply and tell us");
        assertThat(wait).contains("do not travel to the airport").contains("keep your place in the queue");
        assertThat(cancelled).contains("do not travel to the airport")
                .contains("Rebooking for later days opens when the airline's booking system is back");
        assertThat(later).contains("We have released your seat so another passenger can use it today");
        assertThat(later).doesNotContain("could not find another seat");
        assertThat(messages.lastMessageOf("P1")).map(Message::text).contains(later);
    }
}
