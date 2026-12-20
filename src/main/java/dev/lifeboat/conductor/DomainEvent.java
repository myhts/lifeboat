package dev.lifeboat.conductor;

import dev.lifeboat.airline.Passenger;
import dev.lifeboat.caseworker.CaseworkerAction;
import dev.lifeboat.caseworker.CaseworkerStep;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.investigator.InvestigatorStep;
import dev.lifeboat.replay.ReplayUpdate;
import dev.lifeboat.scoreboard.Simulator;
import dev.lifeboat.seatdesk.Message;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.Seat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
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

    public static Map<String, Object> seatReleased(Passenger passenger, Seat seat) {
        return Map.of("passengerId", passenger.id(), "seatId", seat.id());
    }

    /** The plan card drawn by code: the action, the seat (or null), the next update time and what is owed. */
    public static Map<String, Object> planUpdated(Plan plan, int owed) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("passengerId", plan.passengerId());
        data.put("action", plan.action().name());
        data.put("seat", plan.seat() == null ? null : Map.of(
                "id", plan.seat().id(),
                "carrier", plan.seat().carrier(),
                "flightNumber", plan.seat().flightNumber(),
                "destination", plan.seat().destination(),
                "departure", plan.seat().departure().toString()));
        data.put("nextUpdateAt", plan.nextUpdateAt() == null ? null : plan.nextUpdateAt().toString());
        data.put("owed", owed);
        return Collections.unmodifiableMap(data);
    }

    public static Map<String, Object> scoreboardNumbers(Simulator.Numbers with, Simulator.Numbers without) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("with", numbersMap(with));
        data.put("without", numbersMap(without));
        return Collections.unmodifiableMap(data);
    }

    private static Map<String, Object> numbersMap(Simulator.Numbers numbers) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("travelledForNothing", numbers.travelledForNothing());
        data.put("toldMinutes", numbers.toldMinutes());
        data.put("seatsFound", numbers.seatsFound());
        data.put("affectedTotal", numbers.affectedTotal());
        return Collections.unmodifiableMap(data);
    }

    /** The flight blocks of the dot grids: flight number, start index and count. */
    public static List<Map<String, Object>> stateGroups(List<Simulator.Group> groups) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Simulator.Group group : groups) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("flightNumber", group.flightNumber());
            entry.put("start", group.start());
            entry.put("count", group.count());
            list.add(Collections.unmodifiableMap(entry));
        }
        return Collections.unmodifiableList(list);
    }

    /** Only the changed passengers' small state codes travel on the stream, with both numbers and the groups. */
    public static Map<String, Object> passengerStates(List<int[]> withChanges, List<int[]> withoutChanges,
                                                      Map<String, Object> numbers,
                                                      List<Map<String, Object>> groups) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("with", withChanges);
        data.put("without", withoutChanges);
        data.put("numbers", numbers);
        data.put("groups", groups);
        return Collections.unmodifiableMap(data);
    }

    public static Map<String, Object> messageIssued(Message message) {
        return Map.of(
                "passengerId", message.passengerId(),
                "action", message.action().name(),
                "text", message.text());
    }

    /**
     * What the passengers without a seat were told: how many, one of their messages as a sample, and when they
     * were first told anything.
     */
    public static Map<String, Object> othersTold(int count, Message sample, LocalDateTime firstAt) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("count", count);
        data.put("firstAt", firstAt.toString());
        data.put("action", sample.action().name());
        data.put("text", sample.text());
        data.put("at", sample.issuedAt().toString());
        return Collections.unmodifiableMap(data);
    }

    public static Map<String, Object> passengerReply(String passengerId, String text) {
        return Map.of("passengerId", passengerId, "text", text);
    }

    public static Map<String, Object> caseworkerStep(CaseworkerStep step) {
        return Map.of("number", step.number(), "model", step.model(), "tool", step.tool(),
                "arguments", step.arguments(), "result", step.result(), "thought", step.thought());
    }

    public static Map<String, Object> caseworkerAction(String passengerId, CaseworkerAction action,
                                                       boolean flagged) {
        return Map.of(
                "passengerId", passengerId,
                "action", action.name(),
                "sentence", action.sentence(),
                "flagged", flagged);
    }

    public static Map<String, Object> error(String task, RuntimeException failure) {
        return Map.of("task", task, "message", failure.toString());
    }
}
