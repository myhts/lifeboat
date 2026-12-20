package dev.lifeboat.conductor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.investigator.AssistantTurn;
import dev.lifeboat.investigator.ModelClient;
import dev.lifeboat.investigator.ToolCall;
import dev.lifeboat.replay.ReplayClock;
import dev.lifeboat.replay.ReplayUpdate;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.shutdown=immediate", "lifeboat.mode=recorded"})
@Import(SseEndpointTest.Fixture.class)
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

    @Test
    void aPlanChangeReachesTheStream() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/events"))
                .header("Accept", "text/event-stream")
                .build();
        ExecutorService reader = Executors.newSingleThreadExecutor();
        Future<String> found = reader.submit(() -> {
            HttpResponse<Stream<String>> response = client.sendAsync(request, HttpResponse.BodyHandlers.ofLines())
                    .get(2, TimeUnit.SECONDS);
            try (Stream<String> lines = response.body()) {
                return lines.filter(line -> line.contains("\"type\":\"message.issued\""))
                        .findFirst().orElse("");
            }
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (eventLog.subscriberCount() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(eventLog.subscriberCount()).isGreaterThan(0);

        conductor.onUpdate(update("u01", false));
        conductor.onUpdate(update("u02", false));

        String line = found.get(5, TimeUnit.SECONDS);
        reader.shutdownNow();

        assertThat(line).contains("message.issued");
        assertThat(line).contains("come to the airport");
    }

    @Test
    void aPageThatConnectsMidRunFirstGetsTheLogSoFar() throws Exception {
        eventLog.append(replayClock.now(), "replay.update",
                Map.of("id", "u-mid-run", "text", "Already logged before the page connected."));
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/events"))
                .header("Accept", "text/event-stream")
                .build();
        ExecutorService reader = Executors.newSingleThreadExecutor();
        Future<String> found = reader.submit(() -> {
            HttpResponse<Stream<String>> response = client.sendAsync(request, HttpResponse.BodyHandlers.ofLines())
                    .get(2, TimeUnit.SECONDS);
            try (Stream<String> lines = response.body()) {
                return lines.filter(line -> line.contains("u-mid-run"))
                        .findFirst().orElse("");
            }
        });

        String line = found.get(5, TimeUnit.SECONDS);
        reader.shutdownNow();

        assertThat(line).contains("replay.update");
        assertThat(line).contains("Already logged before the page connected.");
    }
}
