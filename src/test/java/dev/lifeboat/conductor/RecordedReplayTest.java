package dev.lifeboat.conductor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.airline.AirlineGenerator;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.investigator.Guard;
import dev.lifeboat.investigator.Investigator;
import dev.lifeboat.investigator.RecordedModelClient;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.seatdesk.Messages;
import dev.lifeboat.seatdesk.SeatDesk;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class RecordedReplayTest {

    @Test
    void recordedReplayIssuesOneMessageForTheDemoPassengerAtU02() throws Exception {
        ReplayScript script = ReplayScript.load("/replay/replay1.json");
        ReplayClock clock = new ReplayClock(script.start());
        Airline airline = AirlineGenerator.generate(1L);
        FakeBookingSystem bookingSystem = new FakeBookingSystem();
        Investigator investigator = new Investigator(
                new Guard(clock, Duration.ofSeconds(1)),
                new RecordedModelClient(RecordedModelClient.readClasspath("/recorded/answers.json")),
                bookingSystem);
        SeatDesk seatDesk = new SeatDesk(airline, Rulebook.load("/rules/rulebook.yaml"));
        EventLog log = new EventLog();
        Conductor conductor = new Conductor(log, clock, airline, investigator, seatDesk, new Messages(),
                bookingSystem, script, 100_000);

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
    }
}
