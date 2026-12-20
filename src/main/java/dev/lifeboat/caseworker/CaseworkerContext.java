package dev.lifeboat.caseworker;

import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.Seat;
import java.util.List;

/** Everything the Caseworker sees for one passenger reply: their records, plan, options, facts and message. */
public record CaseworkerContext(
        Passenger passenger,
        Plan plan,
        List<Seat> options,
        DisruptionFacts facts,
        String message) {

    public CaseworkerContext {
        options = List.copyOf(options);
        message = message == null ? "" : message;
    }
}
