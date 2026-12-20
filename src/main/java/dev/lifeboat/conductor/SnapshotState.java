package dev.lifeboat.conductor;

import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.guard.Caps;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.seatdesk.Plan;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The demo passenger's view as the snapshot sees it: who they are, the last facts, their plan and their chat.
 * The Conductor updates it inside the event log's lock, under the same lock the snapshot is built with.
 */
public final class SnapshotState {

    /** What the phone view shows for the one demo passenger. */
    public record Demo(String id, String name, String flightNumber, String message, LocalDateTime messageAt) {
    }

    /** The same ISO form Jackson writes for an event's {@code at}, so a bubble and its live event share a key. */
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final List<Map<String, Object>> chat = new ArrayList<>();
    private Demo demo;
    private DisruptionFacts lastFacts;
    private Plan demoPlan;
    private int demoOwed;
    private List<Integer> stateCodes = List.of();
    private List<Integer> baselineStateCodes = List.of();
    private List<Map<String, Object>> stateGroups = List.of();
    private Map<String, Object> scoreboard = Map.of();
    private Map<String, Object> othersTold;

    /** Forgets everything for a fresh run. */
    synchronized void reset() {
        demo = null;
        lastFacts = null;
        demoPlan = null;
        demoOwed = 0;
        othersTold = null;
        chat.clear();
    }

    synchronized Optional<Demo> demo() {
        return Optional.ofNullable(demo);
    }

    synchronized Demo currentDemo() {
        return demo;
    }

    synchronized void setFacts(DisruptionFacts facts) {
        lastFacts = facts;
    }

    synchronized void setDemo(Demo demo) {
        this.demo = demo;
    }

    synchronized void setPlan(Plan plan, int owed) {
        demoPlan = plan;
        demoOwed = owed;
    }

    synchronized void setScoreboard(List<Integer> with, List<Integer> without,
                                    List<Map<String, Object>> groups, Map<String, Object> numbers) {
        stateCodes = List.copyOf(with);
        baselineStateCodes = List.copyOf(without);
        stateGroups = List.copyOf(groups);
        scoreboard = numbers;
    }

    /** When the passengers without a seat were first told anything in this run; {@code now} if not yet. */
    synchronized LocalDateTime othersFirstToldAt(LocalDateTime now) {
        return othersTold == null ? now : LocalDateTime.parse((String) othersTold.get("firstAt"));
    }

    synchronized void setOthersTold(Map<String, Object> told) {
        othersTold = told;
    }

    synchronized void addChat(String role, String text, LocalDateTime at, boolean flagged) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("role", role);
        entry.put("text", text);
        entry.put("at", ISO.format(at));
        entry.put("flagged", flagged);
        chat.add(Collections.unmodifiableMap(entry));
    }

    /** The one snapshot a page gets when it connects: facts, demo identity and chat, plan card, caps, states. */
    synchronized Map<String, Object> snapshot(ReplayClock clock, Caps caps, boolean running) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("at", ISO.format(clock.now()));
        data.put("running", running);
        DisruptionFacts facts = lastFacts;
        data.put("facts", facts == null ? null : DomainEvent.factsUpdated(facts));
        Demo current = demo;
        data.put("demo", current == null ? null
                : Map.of("id", current.id(), "name", current.name(), "flightNumber", current.flightNumber()));
        data.put("chat", List.copyOf(chat));
        Plan plan = demoPlan;
        data.put("plan", plan == null ? null : DomainEvent.planUpdated(plan, demoOwed));
        data.put("stateCodes", stateCodes);
        data.put("baselineStateCodes", baselineStateCodes);
        data.put("stateGroups", stateGroups);
        data.put("scoreboard", scoreboard);
        data.put("othersTold", othersTold);
        Caps.Reached reached = caps.reached();
        data.put("capReached", reached != null);
        data.put("dailyCap", reached == null ? 0 : reached.limit());
        data.put("capKind", reached == null ? null : reached.kind().label());
        return data;
    }
}
