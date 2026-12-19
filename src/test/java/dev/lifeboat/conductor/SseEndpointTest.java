package dev.lifeboat.conductor;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.replay.ReplayUpdate;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.shutdown=immediate")
class SseEndpointTest {

    @LocalServerPort
    private int port;

    @Autowired
    private Conductor conductor;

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
        Thread.sleep(200);
        conductor.onUpdate(update("u01", false));
        conductor.onUpdate(update("u02", false));

        String line = found.get(5, TimeUnit.SECONDS);
        reader.shutdownNow();

        assertThat(line).contains("message.issued");
        assertThat(line).contains("come to the airport");
    }
}
