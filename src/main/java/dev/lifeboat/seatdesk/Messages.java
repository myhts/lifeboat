package dev.lifeboat.seatdesk;

import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Plain template messages: come, wait at home or cancelled, with the time of the next update. */
public final class Messages {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * The parts of the disruption facts that the message template shows the passenger. Today the template
     * shows none of the five facts, so this record is empty; add a component here (and show it in
     * {@link #template}) when a template starts showing a fact.
     */
    private record VisibleFacts() {
        static VisibleFacts of(DisruptionFacts facts) {
            return new VisibleFacts();
        }
    }

    private record Issued(Plan plan, VisibleFacts visibleFacts, Message message) {
    }

    private final Map<String, Issued> lastByPassenger = new HashMap<>();

    /** Forgets the last message sent to each passenger for a fresh run. */
    public void reset() {
        lastByPassenger.clear();
    }

    /** Issues a new message only when the passenger's plan or a fact they can see changes. */
    public Optional<Message> issue(Passenger passenger, Plan plan, DisruptionFacts facts, LocalDateTime now) {
        VisibleFacts visibleFacts = VisibleFacts.of(facts);
        Issued last = lastByPassenger.get(passenger.id());
        if (last != null && samePlan(last.plan(), plan) && last.visibleFacts().equals(visibleFacts)) {
            return Optional.empty();
        }
        Message message = new Message(passenger.id(), plan.action(), template(passenger, plan), now, facts);
        lastByPassenger.put(passenger.id(), new Issued(plan, visibleFacts, message));
        return Optional.of(message);
    }

    /** The last message issued to this passenger in this run, if any. */
    public Optional<Message> lastMessageOf(String passengerId) {
        Issued issued = lastByPassenger.get(passengerId);
        return issued == null ? Optional.empty() : Optional.of(issued.message());
    }

    private static boolean samePlan(Plan a, Plan b) {
        return a.action() == b.action() && Objects.equals(a.seat(), b.seat());
    }

    private static String template(Passenger passenger, Plan plan) {
        String next = plan.nextUpdateAt() == null
                ? "No further update is scheduled."
                : "Next update at " + TIME.format(plan.nextUpdateAt()) + ".";
        return switch (plan.action()) {
            case COME -> "Your flight " + passenger.flightNumber() + " is cancelled. We have held seat "
                    + plan.seat().id() + " on " + plan.seat().carrier() + " " + plan.seat().flightNumber()
                    + " to " + plan.seat().destination() + " at " + TIME.format(plan.seat().departure())
                    + ". Please come to the airport for that flight. " + next;
            case WAIT_AT_HOME -> "Your flight " + passenger.flightNumber()
                    + " is cancelled. Please wait at home and do not travel to the airport yet. " + next;
            case CANCELLED -> "Your flight " + passenger.flightNumber()
                    + " is cancelled and we could not find another seat. " + next;
            case TRAVEL_LATER -> "You chose to travel later; your seat is released and we will send a new plan. "
                    + next;
        };
    }
}
