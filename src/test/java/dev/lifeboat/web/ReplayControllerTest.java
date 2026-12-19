package dev.lifeboat.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.shutdown=immediate")
class ReplayControllerTest {

    @LocalServerPort
    private int port;

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    @Test
    void replayStartsOnceAndDemoIsNotFoundBeforeItIsChosen() throws Exception {
        HttpClient client = HttpClient.newHttpClient();

        HttpResponse<String> demo = client.send(
                HttpRequest.newBuilder(uri("/api/demo")).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(demo.statusCode()).isEqualTo(404);

        HttpResponse<String> first = client.send(
                HttpRequest.newBuilder(uri("/api/replay")).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(first.statusCode()).isEqualTo(202);

        HttpResponse<String> second = client.send(
                HttpRequest.newBuilder(uri("/api/replay")).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(second.statusCode()).isEqualTo(409);
    }
}
