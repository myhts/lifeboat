package dev.lifeboat.web;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.conductor.Conductor;
import dev.lifeboat.conductor.EventLog;
import dev.lifeboat.investigator.AssistantTurn;
import dev.lifeboat.investigator.FireworksModelClient;
import dev.lifeboat.investigator.Guard;
import dev.lifeboat.investigator.Investigator;
import dev.lifeboat.investigator.ModelClient;
import dev.lifeboat.investigator.ModelClients;
import dev.lifeboat.investigator.RecordedModelClient;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.rules.Rulebook;
import dev.lifeboat.seatdesk.Messages;
import dev.lifeboat.seatdesk.SeatDesk;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class LifeboatConfig {

    @Bean
    ReplayScript replayScript() {
        return ReplayScript.load("/replay/replay1.json");
    }

    @Bean
    ReplayClock replayClock(ReplayScript script) {
        return new ReplayClock(script.start());
    }

    @Bean
    ModelClient modelClient(
            @Value("${lifeboat.mode:recorded}") String mode,
            @Value("${lifeboat.fireworks-api-key:}") String apiKey,
            @Value("${lifeboat.record:false}") boolean record,
            @Value("${lifeboat.record-file:src/main/resources/recorded/answers.json}") String recordFile) {
        Map<String, AssistantTurn> recorded = RecordedModelClient.readClasspath("/recorded/answers.json");
        return ModelClients.create(mode, apiKey, record, recorded, Path.of(recordFile),
                FireworksModelClient.httpClient());
    }

    @Bean
    Guard guard(ReplayClock clock) {
        return new Guard(clock);
    }

    @Bean
    FakeBookingSystem bookingSystem() {
        return new FakeBookingSystem();
    }

    @Bean
    Investigator investigator(Guard guard, ModelClient modelClient, FakeBookingSystem bookingSystem) {
        return new Investigator(guard, modelClient, bookingSystem);
    }

    @Bean
    Rulebook rulebook() {
        return Rulebook.load("/rules/rulebook.yaml");
    }

    @Bean
    SeatDesk seatDesk(Airline airline, Rulebook rulebook) {
        return new SeatDesk(airline, rulebook);
    }

    @Bean
    Messages messages() {
        return new Messages();
    }

    @Bean
    EventLog eventLog() {
        return new EventLog();
    }

    @Bean
    Conductor conductor(EventLog log, ReplayClock clock, Airline airline, Investigator investigator,
                        SeatDesk seatDesk, Messages messages, FakeBookingSystem bookingSystem,
                        ReplayScript script,
                        @Value("${lifeboat.replay-speed:320}") double speed) {
        return new Conductor(log, clock, airline, investigator, seatDesk, messages, bookingSystem, script, speed);
    }
}
