package dev.lifeboat.conductor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.Json;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayUpdate;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.JsonNode;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.shutdown=immediate", "lifeboat.mode=recorded"})
@Import(SseEndpointTest.Fixture.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class SseEndpointTest {

    private static final String ANSWER = """
            {"groundedFlights":["ZZ119"],"expectedLengthMinutes":300,"lengthConfidence":"MEDIUM",
             "otherAirlinesHit":false,"ownSystemsWorking":false,"airlineAtFault":false}""";

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        @Primary
        ModelClient fixtureModelClient() {
            return request -> switch (request.label()) {
                case "u02/step-1" -> new AssistantTurn("",
                        List.of(new ToolCall("c1", "probe_backup", "{}")));
                case "u02/step-2" -> AssistantTurn.text(ANSWER);
                default -> throw new IllegalStateException("unexpected model call " + request.label());
            };
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private Conductor conductor;

    @Autowired
    private EventLog eventLog;

    @Autowired
    private ReplayClock replayClock;

    private static ReplayUpdate update(String id, boolean healthy) {
        return new ReplayUpdate(id, Duration.ZERO, "Booking systems are down.", healthy,
                "The backup carries a third of requests.", "Other airlines are flying.",
                new DisruptionFacts(Set.of("ZZ119"), Duration.ofMinutes(360),
                        DisruptionFacts.Confidence.MEDIUM, false, false, false));
    }

    private Future<List<String>> connect(String stopWhen) {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/events"))
                .header("Accept", "text/event-stream")
                .build();
        ExecutorService reader = Executors.newSingleThreadExecutor();
        return reader.submit(() -> {
            HttpResponse<Stream<String>> response = client.sendAsync(request, HttpResponse.BodyHandlers.ofLines())
                    .get(2, TimeUnit.SECONDS);
            try (Stream<String> lines = response.body()) {
                List<String> got = new ArrayList<>();
                for (String line : (Iterable<String>) lines::iterator) {
                    got.add(line);
                    if (line.contains(stopWhen)) {
                        break;
                    }
                }
                return got;
            }
        });
    }

    private void awaitSubscriber() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (eventLog.subscriberCount() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(eventLog.subscriberCount()).isGreaterThan(0);
    }

    private static String dataAfter(List<String> lines, String eventName) {
        for (int i = 0; i < lines.size() - 1; i++) {
            if (lines.get(i).equals("event:" + eventName)) {
                return lines.get(i + 1).replaceFirst("data:", "");
            }
        }
        return "";
    }

    @Test
    void aPlanChangeReachesTheStream() throws Exception {
        Future<List<String>> found = connect("\"type\":\"message.issued\"");
        awaitSubscriber();

        conductor.onUpdate(update("u01", false));
        conductor.onUpdate(update("u02", false));

        List<String> lines = found.get(5, TimeUnit.SECONDS);
        String line = lines.stream().filter(l -> l.contains("\"type\":\"message.issued\""))
                .findFirst().orElse("");

        assertThat(line).contains("message.issued");
        assertThat(line).contains("come to the airport");
    }

    @Test
    void aPageThatConnectsMidRunGetsASnapshotThenLiveEvents() throws Exception {
        conductor.onUpdate(update("u01", false));
        conductor.onUpdate(update("u02", false));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while ((conductor.snapshot().get("demo") == null
                || ((List<?>) conductor.snapshot().get("chat")).isEmpty())
                && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(conductor.snapshot().get("demo")).isNotNull();

        Future<List<String>> found = connect("u-live");
        awaitSubscriber();
        eventLog.append(replayClock.now(), "replay.update",
                Map.of("id", "u-live", "text", "After the page connected."));

        List<String> lines = found.get(5, TimeUnit.SECONDS);
        int snapshotAt = lines.indexOf("event:snapshot");
        int domainAt = lines.indexOf("event:domain");

        assertThat(snapshotAt).isNotNegative();
        assertThat(domainAt).isGreaterThan(snapshotAt);
        JsonNode snapshot = Json.MAPPER.readTree(dataAfter(lines, "snapshot"));
        assertThat(snapshot.path("facts").path("groundedFlights").toString()).contains("ZZ119");
        assertThat(snapshot.path("demo").path("id").asString()).isNotBlank();
        assertThat(snapshot.path("plan").path("action").asString()).isEqualTo("COME");
        assertThat(snapshot.path("plan").path("seat").path("id").asString()).isNotBlank();
        assertThat(snapshot.path("stateCodes").isArray()).isTrue();
        assertThat(snapshot.path("stateCodes")).hasSize(163);
        assertThat(snapshot.path("baselineStateCodes")).hasSize(163);
        assertThat(snapshot.path("stateGroups")).hasSize(1);
        assertThat(snapshot.path("stateGroups").get(0).path("flightNumber").asString()).isEqualTo("ZZ119");
        assertThat(snapshot.path("stateGroups").get(0).path("count").asInt()).isEqualTo(163);
        assertThat(snapshot.path("scoreboard").path("with").path("affectedTotal").asInt()).isEqualTo(163);
        assertThat(snapshot.path("running").asBoolean()).isFalse();
        assertThat(snapshot.path("capReached").asBoolean()).isFalse();
        assertThat(snapshot.path("dailyCap").asInt()).isZero();
        assertThat(snapshot.path("capKind").isNull()).isTrue();
        List<String> chat = new ArrayList<>();
        for (JsonNode entry : snapshot.path("chat")) {
            chat.add(entry.path("role").asString() + ":" + entry.path("text").asString());
        }
        assertThat(chat).anyMatch(entry -> entry.startsWith("airline:") && entry.contains("come to the airport"));

        List<String> domainLines = lines.stream()
                .filter(line -> line.startsWith("data:") && line.contains("\"type\""))
                .toList();
        assertThat(domainLines).hasSize(1);
        assertThat(domainLines.getFirst()).contains("u-live");
        assertThat(lines.stream().filter(line -> line.contains("\"type\":\"replay.update\"")))
                .noneMatch(line -> line.contains("u01") || line.contains("u02"));
        assertThat(lines.stream().filter(line -> line.contains("\"type\":\"investigator.step\""))).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> chat(Map<String, Object> snapshot) {
        return (List<Map<String, Object>>) snapshot.get("chat");
    }

    private static boolean hasCaseworkerChat(Map<String, Object> snapshot) {
        return chat(snapshot).stream().anyMatch(entry -> "caseworker".equals(entry.get("role")));
    }

    private static List<DomainEvent> ofType(List<DomainEvent> events, String type) {
        return events.stream().filter(event -> event.type().equals(type)).toList();
    }

    @Test
    void aFlaggedCaseworkerSentenceCarriesItsFlagAndTimeInTheSnapshot() throws Exception {
        List<DomainEvent> events = new ArrayList<>();
        eventLog.subscribe(event -> {
            synchronized (events) {
                events.add(event);
            }
        });
        conductor.onUpdate(update("u01", false));
        conductor.onUpdate(update("u02", false));
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (conductor.snapshot().get("demo") == null && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(conductor.snapshot().get("demo")).isNotNull();
        assertThat(conductor.reply("I'm travelling with my mother in a wheelchair", "visitor-1")).isTrue();
        long replyDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!hasCaseworkerChat(conductor.snapshot()) && System.nanoTime() < replyDeadline) {
            Thread.sleep(10);
        }

        Map<String, Object> snapshot = conductor.snapshot();
        Map<String, Object> passengerEntry = chat(snapshot).stream()
                .filter(entry -> "passenger".equals(entry.get("role"))).findFirst().orElseThrow();
        Map<String, Object> caseworkerEntry = chat(snapshot).stream()
                .filter(entry -> "caseworker".equals(entry.get("role"))).findFirst().orElseThrow();
        assertThat(passengerEntry.get("flagged")).isEqualTo(false);
        assertThat(caseworkerEntry.get("flagged")).isEqualTo(true);

        DomainEvent replyEvent;
        DomainEvent actionEvent;
        synchronized (events) {
            replyEvent = ofType(events, "passenger.reply").getFirst();
            actionEvent = ofType(events, "caseworker.action").getFirst();
        }
        assertThat(java.time.LocalDateTime.parse((String) passengerEntry.get("at")))
                .isEqualTo(replyEvent.at());
        assertThat(java.time.LocalDateTime.parse((String) caseworkerEntry.get("at")))
                .isEqualTo(actionEvent.at());
        assertThat(passengerEntry.get("at")).isEqualTo(
                Json.MAPPER.readTree(Json.MAPPER.writeValueAsString(replyEvent)).path("at").asString());
        assertThat(caseworkerEntry.get("at")).isEqualTo(
                Json.MAPPER.readTree(Json.MAPPER.writeValueAsString(actionEvent)).path("at").asString());
    }

    @Test
    void moreThan256EarlierEventsDoNotFillTheQueueOrCloseTheStream() throws Exception {
        for (int i = 0; i < 300; i++) {
            eventLog.append(replayClock.now(), "replay.update",
                    Map.of("id", "old-" + i, "text", "Earlier event " + i));
        }

        Future<List<String>> found = connect("u-after-flood");
        awaitSubscriber();
        eventLog.append(replayClock.now(), "replay.update",
                Map.of("id", "u-after-flood", "text", "After the flood."));

        List<String> lines = found.get(5, TimeUnit.SECONDS);

        assertThat(lines).contains("event:snapshot");
        assertThat(lines.stream().filter(line -> line.contains("u-after-flood"))).hasSize(1);
        assertThat(lines.stream().filter(line -> line.contains("old-"))).isEmpty();
    }
}
