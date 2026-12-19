package dev.lifeboat.conductor;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.alarm.Alarm;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.investigator.Investigator;
import dev.lifeboat.investigator.InvestigatorStep;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayPlayer;
import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.replay.ReplayUpdate;
import dev.lifeboat.seatdesk.Message;
import dev.lifeboat.seatdesk.Messages;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.SeatDesk;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One queue, one thread: updates, the alarm's wake-up and every state change run here in order, and only the
 * Conductor appends to the event log (ADR 0004, ADR 0005).
 */
public final class Conductor {

    /** What the phone view shows for the one demo passenger. */
    public record Demo(String id, String name, String flightNumber, String message, LocalDateTime messageAt) {
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "conductor");
        thread.setDaemon(true);
        return thread;
    });
    private final EventLog log;
    private final ReplayClock clock;
    private final Airline airline;
    private final Investigator investigator;
    private final SeatDesk seatDesk;
    private final Messages messages;
    private final FakeBookingSystem bookingSystem;
    private final Alarm alarm;
    private final ReplayScript script;
    private final double speed;
    private final AtomicBoolean started = new AtomicBoolean();
    private final Set<String> loggedSeats = new HashSet<>();

    private boolean takeover;
    private ReplayUpdate lastUpdate;
    private volatile Demo demo;

    public Conductor(EventLog log, ReplayClock clock, Airline airline, Investigator investigator,
                     SeatDesk seatDesk, Messages messages, FakeBookingSystem bookingSystem,
                     ReplayScript script, double speed) {
        this.log = log;
        this.clock = clock;
        this.airline = airline;
        this.investigator = investigator;
        this.seatDesk = seatDesk;
        this.messages = messages;
        this.bookingSystem = bookingSystem;
        this.alarm = new Alarm(bookingSystem, this::onAlarmOpen);
        this.script = script;
        this.speed = speed;
    }

    /** Starts replay 1; false when it has already been played. */
    public boolean startReplay() {
        if (!started.compareAndSet(false, true)) {
            return false;
        }
        Thread thread = new Thread(() -> {
            new ReplayPlayer(clock, speed).play(script.updates(), this::onUpdate);
            executor.execute(this::finish);
        }, "replay");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    public Optional<Demo> demo() {
        return Optional.ofNullable(demo);
    }

    /** Called from the replay thread; the work joins the Conductor's one queue. */
    void onUpdate(ReplayUpdate update) {
        executor.execute(() -> handleUpdate(update));
    }

    private void handleUpdate(ReplayUpdate update) {
        lastUpdate = update;
        log.append(clock.now(), "replay.update", Map.of("id", update.id(), "text", update.text()));
        bookingSystem.setHealthy(update.bookingSystemHealthy());
        alarm.check();
        if (takeover) {
            investigateAndPlan(update);
        }
    }

    private void onAlarmOpen() {
        ReplayUpdate trigger = lastUpdate;
        log.append(clock.now(), "alarm.opened", Map.of("breaker", alarm.state()));
        executor.execute(() -> takeover(trigger));
    }

    private void takeover(ReplayUpdate trigger) {
        if (takeover || trigger == null) {
            return;
        }
        takeover = true;
        log.append(clock.now(), "alarm.takeover", Map.of("updateId", trigger.id()));
        investigateAndPlan(trigger);
    }

    private void investigateAndPlan(ReplayUpdate update) {
        DisruptionFacts facts = investigator.investigate(update, investigator.facts(),
                step -> log.append(clock.now(), "investigator.step", stepData(step)));
        log.append(clock.now(), "facts.updated", factsData(facts));
        if (facts.groundedFlights().isEmpty()) {
            return;
        }
        if (demo == null) {
            chooseDemo(facts);
        }
        if (demo == null) {
            return;
        }
        Passenger passenger = airline.passenger(demo.id()).orElseThrow();
        if (!facts.groundedFlights().contains(passenger.flightNumber())) {
            return;
        }
        Plan plan = seatDesk.planFor(passenger, facts, nextUpdateAt(update));
        if (plan.seat() != null && loggedSeats.add(plan.seat().id())) {
            log.append(clock.now(), "seat.held", Map.of(
                    "passengerId", passenger.id(),
                    "seatId", plan.seat().id(),
                    "carrier", plan.seat().carrier(),
                    "flightNumber", plan.seat().flightNumber(),
                    "destination", plan.seat().destination(),
                    "departure", plan.seat().departure().toString()));
        }
        Optional<Message> message = messages.issue(passenger, plan, facts, clock.now());
        message.ifPresent(m -> {
            demo = new Demo(passenger.id(), passenger.name(), passenger.flightNumber(), m.text(), m.issuedAt());
            log.append(clock.now(), "message.issued", Map.of(
                    "passengerId", m.passengerId(),
                    "action", m.action().name(),
                    "text", m.text()));
        });
    }

    private void chooseDemo(DisruptionFacts facts) {
        String firstGrounded = airline.flights().stream()
                .filter(flight -> facts.groundedFlights().contains(flight.number()))
                .map(Flight::number)
                .findFirst()
                .orElse(null);
        if (firstGrounded == null) {
            return;
        }
        seatDesk.topRanked(firstGrounded).ifPresent(passenger -> {
            demo = new Demo(passenger.id(), passenger.name(), passenger.flightNumber(), null, null);
            log.append(clock.now(), "demo.passenger", Map.of(
                    "id", passenger.id(), "name", passenger.name(), "flightNumber", passenger.flightNumber()));
        });
    }

    private LocalDateTime nextUpdateAt(ReplayUpdate update) {
        List<ReplayUpdate> all = script.updates();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id().equals(update.id())) {
                return i + 1 < all.size() ? script.start().plus(all.get(i + 1).at()) : null;
            }
        }
        return null;
    }

    private void finish() {
        log.append(clock.now(), "replay.finished", Map.of());
    }

    private static Map<String, Object> stepData(InvestigatorStep step) {
        return Map.of("number", step.number(), "tool", step.tool(), "arguments", step.arguments(),
                "result", step.result(), "thought", step.thought());
    }

    private static Map<String, Object> factsData(DisruptionFacts facts) {
        return Map.of(
                "groundedFlights", List.copyOf(facts.groundedFlights()),
                "expectedLengthMinutes", facts.expectedLength().toMinutes(),
                "lengthConfidence", facts.lengthConfidence().name(),
                "otherAirlinesHit", facts.otherAirlinesHit(),
                "ownSystemsWorking", facts.ownSystemsWorking(),
                "airlineAtFault", facts.airlineAtFault());
    }
}
