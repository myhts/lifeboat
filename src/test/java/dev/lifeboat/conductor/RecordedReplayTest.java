package dev.lifeboat.conductor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.AirlineGenerator;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.caseworker.Caseworker;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.guard.Caps;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.investigator.Investigator;
import dev.lifeboat.model.RecordedModelClient;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.replay.ReplayUpdate;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.seatdesk.Messages;
import dev.lifeboat.seatdesk.SeatDesk;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class RecordedReplayTest {

    private static Conductor conductor(ReplayScript script, EventLog log, double speed) {
        ReplayClock clock = new ReplayClock(script.start());
        Airline airline = AirlineGenerator.generate(1L);
        FakeBookingSystem bookingSystem = new FakeBookingSystem();
        Guard guard = new Guard(clock, Duration.ofSeconds(1));
        RecordedModelClient model = new RecordedModelClient(
                RecordedModelClient.readClasspath("/recorded/answers.json"));
        Investigator investigator = new Investigator(guard, model, bookingSystem);
        Rulebook rulebook = Rulebook.load("/rules/rulebook.yaml");
        SeatDesk seatDesk = new SeatDesk(airline, rulebook);
        return new Conductor(log, clock, airline, investigator, seatDesk, new Messages(),
                bookingSystem, script, speed, new Caseworker(guard, model), new Caps(), rulebook);
    }

    private static void awaitFinished(AtomicInteger finished, int count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (finished.get() < count && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(finished.get()).isEqualTo(count);
    }

    @Test
    void recordedReplayIssuesOneMessageForTheDemoPassengerAtU02() throws Exception {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        EventLog log = new EventLog();
        Conductor conductor = conductor(script, log, 100_000);

        List<DomainEvent> events = new ArrayList<>();
        CountDownLatch finished = new CountDownLatch(1);
        log.subscribe(event -> {
            synchronized (events) {
                events.add(event);
            }
            if (event.type().equals("replay.finished")) {
                finished.countDown();
            }
        });

        assertThat(conductor.startReplay()).isTrue();
        assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();

        List<DomainEvent> messages;
        synchronized (events) {
            messages = events.stream().filter(event -> event.type().equals("message.issued")).toList();
        }
        assertThat(messages).hasSize(1);
        assertThat(messages.getFirst().at()).isEqualTo(script.start().plusSeconds(600));
        assertThat(messages.getFirst().data().get("text").toString()).contains("come to the airport");

        @SuppressWarnings("unchecked")
        List<java.util.Map<String, Object>> chat =
                (List<java.util.Map<String, Object>>) conductor.snapshot().get("chat");
        java.util.Map<String, Object> airline = chat.stream()
                .filter(entry -> "airline".equals(entry.get("role"))).findFirst().orElseThrow();
        assertThat(java.time.LocalDateTime.parse((String) airline.get("at")))
                .isEqualTo(messages.getFirst().at());
        assertThat(airline.get("flagged")).isEqualTo(false);
    }

    @Test
    void passengersWithoutASeatAreToldOnceAndThePageCanShowIt() throws Exception {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        EventLog log = new EventLog();
        Conductor conductor = conductor(script, log, 100_000);

        List<DomainEvent> events = new ArrayList<>();
        CountDownLatch finished = new CountDownLatch(1);
        log.subscribe(event -> {
            synchronized (events) {
                events.add(event);
            }
            if (event.type().equals("replay.finished")) {
                finished.countDown();
            }
        });

        assertThat(conductor.snapshot().get("copyTakenAt")).isEqualTo(script.start().minusMinutes(5).toString());
        assertThat(conductor.snapshot().get("othersTold")).isNull();

        assertThat(conductor.startReplay()).isTrue();
        assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();

        List<DomainEvent> told;
        synchronized (events) {
            told = events.stream().filter(event -> event.type().equals("others.told")).toList();
        }
        assertThat(told).isNotEmpty();
        DomainEvent first = told.getFirst();
        assertThat(first.at()).isEqualTo(script.start().plusSeconds(600));
        assertThat((int) first.data().get("count")).isGreaterThan(1000);
        assertThat(first.data().get("text").toString()).isNotBlank();

        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> inSnapshot =
                (java.util.Map<String, Object>) conductor.snapshot().get("othersTold");
        assertThat(inSnapshot).isEqualTo(told.getLast().data());
        assertThat(told).allSatisfy(event ->
                assertThat(event.data().get("firstAt")).isEqualTo(script.start().plusSeconds(600).toString()));
    }

    @Test
    void replayCanBePlayedAgainAndStartsFresh() throws Exception {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        EventLog log = new EventLog();
        Conductor conductor = conductor(script, log, 100_000);

        List<DomainEvent> events = new ArrayList<>();
        AtomicInteger finished = new AtomicInteger();
        log.subscribe(event -> {
            synchronized (events) {
                events.add(event);
            }
            if (event.type().equals("replay.finished")) {
                finished.incrementAndGet();
            }
        });

        assertThat(conductor.startReplay()).isTrue();
        awaitFinished(finished, 1);
        assertThat(conductor.startReplay()).isTrue();
        awaitFinished(finished, 2);

        List<DomainEvent> secondRun;
        synchronized (events) {
            int secondStart = -1;
            for (int i = 0; i < events.size(); i++) {
                if (events.get(i).type().equals("run.started")) {
                    secondStart = i;
                }
            }
            assertThat(secondStart).isPositive();
            secondRun = List.copyOf(events.subList(secondStart, events.size()));
        }
        assertThat(secondRun.getFirst().type()).isEqualTo("run.started");
        assertThat(secondRun.getFirst().seq()).isEqualTo(1);
        assertThat(secondRun.getFirst().at()).isEqualTo(script.start());
        assertThat(secondRun.stream().filter(event -> event.type().equals("message.issued")).toList())
                .singleElement()
                .satisfies(message -> assertThat(message.at()).isAfterOrEqualTo(script.start().plusSeconds(600)));
        assertThat(secondRun.stream().filter(event -> event.type().equals("seat.held")).toList()).hasSize(1);
        assertThat(conductor.demo()).isPresent();
    }

    @Test
    void recordedReplayTellsEveryAffectedPassengerAndScoresTheRun() throws Exception {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        EventLog log = new EventLog();
        Conductor conductor = conductor(script, log, 100_000);
        List<DomainEvent> events = new ArrayList<>();
        CountDownLatch finished = new CountDownLatch(1);
        log.subscribe(event -> {
            synchronized (events) {
                events.add(event);
            }
            if (event.type().equals("replay.finished")) {
                finished.countDown();
            }
        });

        assertThat(conductor.startReplay()).isTrue();
        assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();

        List<DomainEvent> told;
        synchronized (events) {
            told = events.stream().filter(event -> event.type().equals("passengers.told")).toList();
        }
        assertThat(told).hasSize(1);
        assertThat(told.getFirst().at()).isEqualTo(script.start().plusSeconds(600));

        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> with =
                (java.util.Map<String, Object>) ((java.util.Map<String, Object>) conductor.snapshot()
                        .get("scoreboard")).get("with");
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> without =
                (java.util.Map<String, Object>) ((java.util.Map<String, Object>) conductor.snapshot()
                        .get("scoreboard")).get("without");
        assertThat(with.get("affectedTotal")).isEqualTo(1188);
        assertThat(with.get("toldMinutes")).isEqualTo(10);
        assertThat(without.get("toldMinutes")).isEqualTo(180);
        assertThat(with.get("seatsFound")).isEqualTo(97);
        assertThat(without.get("seatsFound")).isEqualTo(97);
        assertThat((Integer) with.get("travelledForNothing"))
                .isLessThan((Integer) without.get("travelledForNothing"));
        assertThat((List<?>) conductor.snapshot().get("stateCodes")).hasSize(1188);
        assertThat((List<?>) conductor.snapshot().get("stateGroups")).hasSize(8);
    }

    @Test
    void snapshotCarriesWhetherARunIsOn() throws Exception {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        ReplayScript slow = new ReplayScript(script.start(), List.of(
                new ReplayUpdate("u01", Duration.ofSeconds(1), "Still waiting.", true, "", "",
                        DisruptionFacts.none())));
        EventLog log = new EventLog();
        Conductor conductor = conductor(slow, log, 1);
        CountDownLatch finished = new CountDownLatch(1);
        log.subscribe(event -> {
            if (event.type().equals("replay.finished")) {
                finished.countDown();
            }
        });

        assertThat(conductor.snapshot().get("running")).isEqualTo(false);
        assertThat(conductor.startReplay()).isTrue();
        assertThat(conductor.snapshot().get("running")).isEqualTo(true);
        assertThat(finished.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(conductor.snapshot().get("running")).isEqualTo(false);
    }

    @Test
    void aRunningReplayRefusesAnotherStart() {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        ReplayScript slow = new ReplayScript(script.start(), List.of(
                new ReplayUpdate("u01", Duration.ofHours(1), "Still waiting.", true, "", "",
                        DisruptionFacts.none())));
        Conductor conductor = conductor(slow, new EventLog(), 1);

        assertThat(conductor.startReplay()).isTrue();
        assertThat(conductor.startReplay()).isFalse();
    }
}
