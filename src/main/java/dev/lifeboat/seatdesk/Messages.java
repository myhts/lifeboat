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
        boolean newSeat = last != null && last.plan().action() == Plan.Action.COME
                && plan.action() == Plan.Action.COME;
        Message message = new Message(passenger.id(), plan.action(), template(passenger, plan, newSeat), now, facts);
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

    /**
     * Every message has the same four parts, in this order: sorry and what happened; what to do now; what happens
     * next; that they can reply, and when the next update comes. It promises only what is built.
     */
    private static String template(Passenger passenger, Plan plan, boolean newSeat) {
        String sorry = "We're sorry, your flight " + passenger.flightNumber() + " is cancelled";
        String laterDays = "Rebooking for later days opens when the airline's booking system is back. ";
        String next = plan.nextUpdateAt() == null
                ? "No further update is scheduled."
                : "Next update at " + TIME.format(plan.nextUpdateAt()) + ".";
        return switch (plan.action()) {
            case COME -> (newSeat ? "Your seat has changed. We now hold seat " : sorry
                    + ". We have held a seat for you: seat ") + plan.seat().id() + " on "
                    + plan.seat().carrier() + " " + plan.seat().flightNumber() + " to "
                    + plan.seat().destination() + " at " + TIME.format(plan.seat().departure())
                    + (newSeat ? " for you" : "")
                    + ". Please come to the airport for that flight. If that time does not work for you, reply"
                    + " and tell us. " + next;
            case WAIT_AT_HOME -> sorry + ". Please wait at home for now and do not travel to the airport: we are"
                    + " still looking for a seat for you today, and you keep your place in the queue while you"
                    + " wait. Reply if there is something we should know. " + next;
            case CANCELLED -> sorry + " and we have no seat left for you today. Please do not travel to the"
                    + " airport. " + laterDays + "Reply if there is something we should know. " + next;
            case TRAVEL_LATER -> "Thank you for telling us. We have released your seat so another passenger can"
                    + " use it today. " + laterDays + next;
        };
    }
}
