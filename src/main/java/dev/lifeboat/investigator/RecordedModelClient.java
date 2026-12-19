package dev.lifeboat.investigator;

import dev.lifeboat.Json;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.NoSuchElementException;
import tools.jackson.core.type.TypeReference;

/** Plays saved model answers by call label; a missing answer throws, so the Investigator falls back to rules. */
public final class RecordedModelClient implements ModelClient {

    private final Map<String, AssistantTurn> answers;

    public RecordedModelClient(Map<String, AssistantTurn> answers) {
        this.answers = Map.copyOf(answers);
    }

    public static Map<String, AssistantTurn> readClasspath(String resource) {
        try (InputStream in = RecordedModelClient.class.getResourceAsStream(resource)) {
            if (in == null) {
                return Map.of();
            }
            return Json.MAPPER.readValue(in, new TypeReference<>() {
            });
        } catch (IOException e) {
            throw new IllegalStateException("could not read recorded answers " + resource, e);
        }
    }

    public static RecordedModelClient fromClasspath(String resource) {
        return new RecordedModelClient(readClasspath(resource));
    }

    @Override
    public AssistantTurn complete(ModelRequest request) {
        AssistantTurn turn = answers.get(request.label());
        if (turn == null) {
            throw new NoSuchElementException("no recorded answer for " + request.label());
        }
        return turn;
    }
}
