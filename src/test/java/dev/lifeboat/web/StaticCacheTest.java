package dev.lifeboat.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.shutdown=immediate", "lifeboat.mode=recorded"})
class StaticCacheTest {

    @LocalServerPort
    private int port;

    private final HttpClient client = HttpClient.newHttpClient();

    @Test
    void staticFilesIgnoreLastModifiedAndAreNotStored() throws Exception {
        for (String path : List.of("/", "/styles.css", "/js/stream.js")) {
            HttpResponse<Void> response = client.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                            .header("If-Modified-Since", "Fri, 01 Feb 1980 00:00:00 GMT")
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.discarding());

            assertThat(response.statusCode()).as("%s status", path).isEqualTo(200);
            assertThat(response.headers().firstValue("Cache-Control"))
                    .as("%s Cache-Control", path)
                    .hasValueSatisfying(value -> assertThat(value).contains("no-store"));
        }
    }
}
