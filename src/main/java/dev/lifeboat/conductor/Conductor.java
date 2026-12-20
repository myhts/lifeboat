package dev.lifeboat.conductor;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.alarm.Alarm;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.investigator.Investigator;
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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One queue, one thread: updates, the alarm's wake-up and every state change run here in order, and only the
 * Conductor appends to the event log (ADR 0004, ADR 0005).
 */
public final class Conductor {

    private static final Logger LOG = LoggerFactory.getLogger(Conductor.class);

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
    private final DemoSelector demoSelector;
    private final double speed;
    private final AtomicBoolean running = new AtomicBoolean();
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
        this.demoSelector = new DemoSelector(airline, seatDesk);
        this.speed = speed;
    }

    /** Starts a fresh run of replay 1; false when a run is already playing. */
    public boolean startReplay() {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        submit("replay.start", this::beginRun);
        return true;
    }

    private void beginRun() {
        try {
            resetState();
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
        Thread thread = new Thread(() -> {
            try {
                new ReplayPlayer(clock, speed).play(script.updates(), this::onUpdate);
            } catch (RuntimeException e) {
                LOG.error("Replay failed", e);
            } finally {
                submit("replay.finished", this::finish);
            }
        }, "replay");
        thread.setDaemon(true);
        thread.start();
    }

    /** A fresh run: new clock, new log, and every part's state back to its start. */
    private void resetState() {
        clock.reset();
        log.reset();
        bookingSystem.reset();
        alarm.reset();
        investigator.reset();
        seatDesk.reset();
        messages.reset();
        takeover = false;
        lastUpdate = null;
        demo = null;
        loggedSeats.clear();
        log.append(clock.now(), "run.started", Map.of());
    }

    public Optional<Demo> demo() {
        return Optional.ofNullable(demo);
    }

    /** Called from the replay thread; the work joins the Conductor's one queue. */
    void onUpdate(ReplayUpdate update) {
        submit("replay.update " + update.id(), () -> handleUpdate(update));
    }

    private void handleUpdate(ReplayUpdate update) {
        lastUpdate = update;
        log.append(clock.now(), "replay.update", DomainEvent.replayUpdate(update));
        bookingSystem.setHealthy(update.bookingSystemHealthy());
        alarm.check();
        if (takeover) {
            investigateAndPlan(update);
        }
    }

    private void onAlarmOpen() {
        ReplayUpdate trigger = lastUpdate;
        log.append(clock.now(), "alarm.opened", DomainEvent.alarmOpened(alarm.state()));
        submit("alarm.takeover", () -> takeover(trigger));
    }

    private void takeover(ReplayUpdate trigger) {
        if (takeover || trigger == null) {
            return;
        }
        takeover = true;
        try {
            log.append(clock.now(), "alarm.takeover", DomainEvent.alarmTakeover(trigger.id()));
            investigateAndPlan(trigger);
        } catch (RuntimeException e) {
            takeover = false;
            throw e;
        }
    }

    private void investigateAndPlan(ReplayUpdate update) {
        DisruptionFacts facts = investigator.investigate(update, investigator.facts(),
                step -> log.append(clock.now(), "investigator.step", DomainEvent.investigatorStep(step)));
        log.append(clock.now(), "facts.updated", DomainEvent.factsUpdated(facts));
        if (facts.groundedFlights().isEmpty()) {
            return;
        }
        if (demo == null) {
            demoSelector.select(facts).ifPresent(passenger -> {
                demo = new Demo(passenger.id(), passenger.name(), passenger.flightNumber(), null, null);
                log.append(clock.now(), "demo.passenger", DomainEvent.demoPassenger(passenger));
            });
        }
        if (demo == null) {
            return;
        }
        Passenger passenger = airline.passenger(demo.id()).orElseThrow();
        if (!facts.groundedFlights().contains(passenger.flightNumber())) {
            return;
        }
        Plan plan = seatDesk.planFor(passenger, facts, script.nextUpdateAfter(update.id()));
        if (plan.seat() != null && loggedSeats.add(plan.seat().id())) {
            log.append(clock.now(), "seat.held", DomainEvent.seatHeld(passenger, plan.seat()));
        }
        Optional<Message> message = messages.issue(passenger, plan, facts, clock.now());
        message.ifPresent(m -> {
            demo = new Demo(passenger.id(), passenger.name(), passenger.flightNumber(), m.text(), m.issuedAt());
            log.append(clock.now(), "message.issued", DomainEvent.messageIssued(m));
        });
    }

    private void submit(String task, Runnable work) {
        executor.execute(() -> {
            try {
                work.run();
            } catch (RuntimeException e) {
                LOG.error("Conductor task failed: {}", task, e);
                try {
                    log.append(clock.now(), "error", DomainEvent.error(task, e));
                } catch (RuntimeException appendFailure) {
                    LOG.error("Could not append error event for {}", task, appendFailure);
                }
            }
        });
    }

    private void finish() {
        // Clear the flag before listeners see "finished", so a Play click right then is accepted; its
        // beginRun queues behind this task on the one thread.
        running.set(false);
        log.append(clock.now(), "replay.finished", Map.of());
    }
}
