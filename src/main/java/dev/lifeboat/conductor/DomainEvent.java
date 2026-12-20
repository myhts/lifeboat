package dev.lifeboat.conductor;

import dev.lifeboat.airline.Passenger;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.investigator.InvestigatorStep;
import dev.lifeboat.replay.ReplayUpdate;
import dev.lifeboat.seatdesk.Message;
import dev.lifeboat.seatdesk.Seat;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** One thing that happened, with scenario time, appended to the log by the Conductor. */
public record DomainEvent(long seq, LocalDateTime at, String type, Map<String, Object> data) {

    public static Map<String, Object> replayUpdate(ReplayUpdate update) {
        return Map.of("id", update.id(), "text", update.text());
    }

    public static Map<String, Object> alarmOpened(String breaker) {
        return Map.of("breaker", breaker);
    }

    public static Map<String, Object> alarmTakeover(String updateId) {
        return Map.of("updateId", updateId);
    }

    public static Map<String, Object> investigatorStep(InvestigatorStep step) {
        return Map.of("number", step.number(), "model", step.model(), "tool", step.tool(),
                "arguments", step.arguments(), "result", step.result(), "thought", step.thought());
    }

    public static Map<String, Object> factsUpdated(DisruptionFacts facts) {
        return Map.of(
                "groundedFlights", List.copyOf(facts.groundedFlights()),
                "expectedLengthMinutes", facts.expectedLength().toMinutes(),
                "lengthConfidence", facts.lengthConfidence().name(),
                "otherAirlinesHit", facts.otherAirlinesHit(),
                "ownSystemsWorking", facts.ownSystemsWorking(),
                "airlineAtFault", facts.airlineAtFault());
    }

    public static Map<String, Object> demoPassenger(Passenger passenger) {
        return Map.of("id", passenger.id(), "name", passenger.name(), "flightNumber", passenger.flightNumber());
    }

    public static Map<String, Object> seatHeld(Passenger passenger, Seat seat) {
        return Map.of(
                "passengerId", passenger.id(),
                "seatId", seat.id(),
                "carrier", seat.carrier(),
                "flightNumber", seat.flightNumber(),
                "destination", seat.destination(),
                "departure", seat.departure().toString());
    }

    public static Map<String, Object> messageIssued(Message message) {
        return Map.of(
                "passengerId", message.passengerId(),
                "action", message.action().name(),
                "text", message.text());
    }

    public static Map<String, Object> error(String task, RuntimeException failure) {
        return Map.of("task", task, "message", failure.toString());
    }
}
