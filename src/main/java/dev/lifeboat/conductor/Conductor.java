package dev.lifeboat.conductor;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.Flight;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.alarm.Alarm;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.caseworker.Caseworker;
import dev.lifeboat.caseworker.CaseworkerAction;
import dev.lifeboat.caseworker.CaseworkerContext;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.guard.Caps;
import dev.lifeboat.investigator.Investigator;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayPlayer;
import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.replay.ReplayUpdate;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.scoreboard.Simulator;
import dev.lifeboat.seatdesk.Message;
import dev.lifeboat.seatdesk.Messages;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.SeatDesk;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One queue, one thread: updates, the alarm's wake-up, passenger replies and every state change run here in order,
 * and only the Conductor appends to the event log (ADR 0004, ADR 0005). It calls each agent and logs its steps and
 * outcome generically; the agents own their prompts, tools and parsing.
 */
public final class Conductor {

    private static final Logger LOG = LoggerFactory.getLogger(Conductor.class);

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
    private final Caseworker caseworker;
    private final Caps caps;
    private final Simulator simulator;
    private final SnapshotState state = new SnapshotState();
    private final AtomicBoolean running = new AtomicBoolean();
    private final Set<String> loggedSeats = new HashSet<>();

    private boolean takeover;
    private boolean allTold;
    private ReplayUpdate lastUpdate;
    private String runVisitor = "anonymous";

    public Conductor(EventLog log, ReplayClock clock, Airline airline, Investigator investigator,
                     SeatDesk seatDesk, Messages messages, FakeBookingSystem bookingSystem,
                     ReplayScript script, double speed, Caseworker caseworker, Caps caps, Rulebook rulebook) {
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
        this.caseworker = caseworker;
        this.caps = caps;
        this.simulator = new Simulator(airline, rulebook, script.start());
        state.setScoreboard(simulator.withCodes(), simulator.withoutCodes(),
                DomainEvent.stateGroups(simulator.groups()),
                DomainEvent.scoreboardNumbers(simulator.withNumbers(), simulator.withoutNumbers()));
        caps.onDailyCap((kind, limit) -> log.append(clock.now(), "cap.reached",
                Map.of("kind", kind.label(), "dailyCap", limit)));
    }

    /** Starts a fresh run of replay 1 paid for by no named visitor; false when a run is already playing. */
    public boolean startReplay() {
        return startReplay("anonymous");
    }

    /** Starts a fresh run of replay 1; the visitor who clicked Start pays for this run's Investigator calls. */
    public boolean startReplay(String visitorId) {
        if (!running.compareAndSet(false, true)) {
            return false;
        }
        submit("replay.start", () -> {
            runVisitor = visitorId == null || visitorId.isBlank() ? "anonymous" : visitorId;
            beginRun();
        });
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
        simulator.reset();
        takeover = false;
        allTold = false;
        lastUpdate = null;
        state.reset();
        state.setScoreboard(simulator.withCodes(), simulator.withoutCodes(),
                DomainEvent.stateGroups(simulator.groups()),
                DomainEvent.scoreboardNumbers(simulator.withNumbers(), simulator.withoutNumbers()));
        loggedSeats.clear();
        log.append(clock.now(), "run.started", Map.of());
    }

    public Optional<SnapshotState.Demo> demo() {
        return state.demo();
    }

    /** The one snapshot a page gets when it connects: facts, demo identity and chat, plan card, caps, states. */
    public Map<String, Object> snapshot() {
        Map<String, Object> data = new LinkedHashMap<>(state.snapshot(clock, caps, running.get()));
        data.put("copyTakenAt", script.copyTakenAt().toString());
        return data;
    }

    /** Queues a passenger reply on the Conductor's one thread; false when there is no demo passenger yet. */
    public boolean reply(String text, String visitorId) {
        if (text == null || text.isBlank() || state.currentDemo() == null) {
            return false;
        }
        String message = text.trim();
        String visitor = visitorId == null || visitorId.isBlank() ? "anonymous" : visitorId;
        submit("passenger.reply", () -> handleReply(message, visitor));
        return true;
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
        DisruptionFacts facts = investigator.investigate(update, investigator.facts(), runVisitor,
                step -> log.append(clock.now(), "investigator.step", DomainEvent.investigatorStep(step)));
        log.append(clock.now(), "facts.updated", DomainEvent.factsUpdated(facts),
                () -> state.setFacts(facts));
        if (facts.groundedFlights().isEmpty()) {
            emitScoreboard(facts, clock.now());
            return;
        }
        LocalDateTime at = clock.now();
        LocalDateTime next = nextUpdateAfter(update.id());
        seatDesk.planGrounded(facts, next);
        if (state.currentDemo() == null) {
            demoSelector.select(facts).ifPresent(passenger -> {
                SnapshotState.Demo selected = new SnapshotState.Demo(
                        passenger.id(), passenger.name(), passenger.flightNumber(), null, null);
                log.append(at, "demo.passenger", DomainEvent.demoPassenger(passenger),
                        () -> state.setDemo(selected));
            });
        }
        SnapshotState.Demo current = state.currentDemo();
        if (current != null) {
            Passenger passenger = airline.passenger(current.id()).orElseThrow();
            if (facts.groundedFlights().contains(passenger.flightNumber())) {
                Plan plan = seatDesk.planOf(passenger.id())
                        .orElseGet(() -> seatDesk.planFor(passenger, facts, next));
                int owed = seatDesk.owed(passenger, facts);
                if (plan.seat() != null && loggedSeats.add(plan.seat().id())) {
                    log.append(at, "seat.held", DomainEvent.seatHeld(passenger, plan.seat()));
                }
                log.append(at, "plan.updated", DomainEvent.planUpdated(plan, owed),
                        () -> state.setPlan(plan, owed));
            }
        }
        issueMessagesForGrounded(facts, current, at);
        markAllToldIfDone(facts, at);
        emitScoreboard(facts, at);
    }

    /** Logs the passengers.told event when the last affected passenger has been told; the scoreboard reads it. */
    private void markAllToldIfDone(DisruptionFacts facts, LocalDateTime at) {
        if (allTold) {
            return;
        }
        int total = 0;
        for (Flight flight : airline.flights()) {
            if (!facts.groundedFlights().contains(flight.number())) {
                continue;
            }
            for (Passenger passenger : airline.passengersOn(flight.number())) {
                total++;
                if (messages.lastMessageOf(passenger.id()).isEmpty()) {
                    return;
                }
            }
        }
        if (total == 0) {
            return;
        }
        allTold = true;
        log.append(at, "passengers.told", Map.of("told", total, "total", total));
        simulator.markTold(at);
    }

    /**
     * Issues messages for every passenger on a grounded flight. The demo passenger's message is logged to the
     * stream; for the passengers without a seat, one message is logged as a sample with how many got one like it.
     */
    private void issueMessagesForGrounded(DisruptionFacts facts, SnapshotState.Demo current, LocalDateTime now) {
        Message sample = null;
        int withoutSeat = 0;
        for (Flight flight : airline.flights()) {
            if (!facts.groundedFlights().contains(flight.number())) {
                continue;
            }
            for (Passenger passenger : airline.passengersOn(flight.number())) {
                Optional<Plan> plan = seatDesk.planOf(passenger.id());
                if (plan.isEmpty()) {
                    continue;
                }
                if (current != null && current.id().equals(passenger.id())) {
                    issueMessage(passenger, plan.get(), facts, now);
                    continue;
                }
                Optional<Message> issued = messages.issue(passenger, plan.get(), facts, now);
                if (plan.get().seat() == null) {
                    withoutSeat++;
                    if (sample == null && issued.isPresent()) {
                        sample = issued.get();
                    }
                }
            }
        }
        if (sample != null) {
            Map<String, Object> told = DomainEvent.othersTold(withoutSeat, sample, state.othersFirstToldAt(now));
            log.append(now, "others.told", told, () -> state.setOthersTold(told));
        }
    }

    private void emitScoreboard(DisruptionFacts facts, LocalDateTime now) {
        Simulator.Result result = simulator.update(now, facts, seatDesk);
        if (!result.changed()) {
            return;
        }
        Map<String, Object> numbers = DomainEvent.scoreboardNumbers(result.withNumbers(), result.withoutNumbers());
        List<Map<String, Object>> groups = DomainEvent.stateGroups(result.groups());
        log.append(now, "passenger.states",
                DomainEvent.passengerStates(result.withChanges(), result.withoutChanges(), numbers, groups),
                () -> state.setScoreboard(simulator.withCodes(), simulator.withoutCodes(), groups, numbers));
    }

    private void handleReply(String text, String visitorId) {
        SnapshotState.Demo current = state.currentDemo();
        if (current == null) {
            return;
        }
        Passenger passenger = airline.passenger(current.id()).orElseThrow();
        LocalDateTime now = clock.now();
        log.append(now, "passenger.reply", DomainEvent.passengerReply(passenger.id(), text),
                () -> state.addChat("passenger", text, now, false));

        DisruptionFacts facts = investigator.facts();
        Plan planBefore = seatDesk.planOf(passenger.id())
                .orElseGet(() -> seatDesk.planFor(passenger, facts, nextUpdateAfter()));
        CaseworkerContext context = new CaseworkerContext(
                passenger, planBefore, seatDesk.options(passenger), facts, text);
        CaseworkerAction action = caseworker.handle(context, visitorId,
                step -> log.append(clock.now(), "caseworker.step", DomainEvent.caseworkerStep(step)));
        SeatDesk.Applied applied = seatDesk.apply(passenger, action.name(), action.arguments(), facts,
                nextUpdateAfter());
        String sentence = applied.asAsked() ? action.sentence()
                : SeatDesk.outcomeSentence(action.name(), applied);
        CaseworkerAction shown = new CaseworkerAction(action.name(), action.arguments(), sentence);
        LocalDateTime actionAt = clock.now();
        log.append(actionAt, "caseworker.action",
                DomainEvent.caseworkerAction(passenger.id(), shown, applied.flagged()),
                () -> state.addChat("caseworker", sentence, actionAt, applied.flagged()));

        if (applied.released() != null) {
            log.append(actionAt, "seat.released", DomainEvent.seatReleased(passenger, applied.released()));
        }
        if (applied.held() != null) {
            loggedSeats.add(applied.held().id());
            log.append(actionAt, "seat.held", DomainEvent.seatHeld(passenger, applied.held()));
        }
        for (Plan other : applied.otherPlans()) {
            airline.passenger(other.passengerId())
                    .ifPresent(otherPassenger -> messages.issue(otherPassenger, other, facts, actionAt));
        }
        Plan after = applied.plan();
        int owed = seatDesk.owed(passenger, facts);
        if (!samePlan(planBefore, after)) {
            log.append(actionAt, "plan.updated", DomainEvent.planUpdated(after, owed),
                    () -> state.setPlan(after, owed));
            issueMessage(passenger, after, facts, actionAt);
        }
        emitScoreboard(facts, actionAt);
    }

    /** Issues the passenger's next message, if the plan or a visible fact changed, and logs it with its bubble. */
    private void issueMessage(Passenger passenger, Plan plan, DisruptionFacts facts, LocalDateTime now) {
        messages.issue(passenger, plan, facts, now).ifPresent(message -> {
            SnapshotState.Demo updated = new SnapshotState.Demo(
                    passenger.id(), passenger.name(), passenger.flightNumber(), message.text(), message.issuedAt());
            log.append(now, "message.issued", DomainEvent.messageIssued(message), () -> {
                state.setDemo(updated);
                state.addChat("airline", message.text(), message.issuedAt(), false);
            });
        });
    }

    private static boolean samePlan(Plan a, Plan b) {
        return a.action() == b.action() && Objects.equals(a.seat(), b.seat());
    }

    private LocalDateTime nextUpdateAfter() {
        return lastUpdate == null ? null : nextUpdateAfter(lastUpdate.id());
    }

    private LocalDateTime nextUpdateAfter(String updateId) {
        return updateId == null ? null : script.nextUpdateAfter(updateId);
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
