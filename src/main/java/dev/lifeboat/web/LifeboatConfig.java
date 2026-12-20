package dev.lifeboat.web;

import dev.lifeboat.airline.Airline;
import dev.lifeboat.alarm.FakeBookingSystem;
import dev.lifeboat.caseworker.Caseworker;
import dev.lifeboat.conductor.Conductor;
import dev.lifeboat.conductor.EventLog;
import dev.lifeboat.guard.Caps;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.investigator.Investigator;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.FireworksModelClient;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelClients;
import dev.lifeboat.model.RecordedModelClient;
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
    Caps caps() {
        return new Caps();
    }

    @Bean
    Guard guard(ReplayClock clock, Caps caps) {
        ModelClient recorded = new RecordedModelClient(
                RecordedModelClient.readClasspath("/recorded/answers.json"));
        return new Guard(clock, Guard.DEFAULT_TIMEOUT, caps, recorded);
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
    Caseworker caseworker(Guard guard, ModelClient modelClient) {
        return new Caseworker(guard, modelClient);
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
                        ReplayScript script, Caseworker caseworker, Caps caps, Rulebook rulebook,
                        @Value("${lifeboat.replay-speed:320}") double speed) {
        return new Conductor(log, clock, airline, investigator, seatDesk, messages, bookingSystem, script, speed,
                caseworker, caps, rulebook);
    }
}
