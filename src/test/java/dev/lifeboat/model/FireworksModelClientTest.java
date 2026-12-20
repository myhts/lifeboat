package dev.lifeboat.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.lifeboat.Json;
import dev.lifeboat.investigator.Investigator;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class FireworksModelClientTest {

    @Test
    void theSecondStepSendsTheAssistantToolCallAndMatchingToolResult() {
        List<String> bodies = new ArrayList<>();
        HttpTransport transport = (url, key, body) -> {
            bodies.add(body);
            if (bodies.size() == 1) {
                return "{\"choices\":[{\"message\":{\"content\":\"\",\"tool_calls\":[{\"id\":\"call_1\","
                        + "\"type\":\"function\",\"function\":{\"name\":\"probe_backup\",\"arguments\":\"{}\"}}]}}]}";
            }
            return "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}";
        };
        FireworksModelClient client = new FireworksModelClient("the-key", transport, false, Path.of("unused"));
        ModelRequest first = new ModelRequest("u01/step-1",
                List.of(ChatMessage.user("Update: booking systems are down.")), Investigator.TOOLS);

        AssistantTurn turn = client.complete(first);
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.user("Update: booking systems are down."));
        messages.add(ChatMessage.assistant(turn));
        messages.add(ChatMessage.tool(turn.toolCalls().getFirst().id(), "The backup carries a third of requests."));
        client.complete(new ModelRequest("u01/step-2", messages, Investigator.TOOLS));

        assertThat(bodies).hasSize(2);
        JsonNode sent = Json.MAPPER.readTree(bodies.get(1)).path("messages");
        JsonNode assistant = sent.path(1);
        assertThat(assistant.path("role").asString()).isEqualTo("assistant");
        JsonNode call = assistant.path("tool_calls").path(0);
        assertThat(call.path("id").asString()).isEqualTo("call_1");
        assertThat(call.path("type").asString()).isEqualTo("function");
        assertThat(call.path("function").path("name").asString()).isEqualTo("probe_backup");
        JsonNode tool = sent.path(2);
        assertThat(tool.path("role").asString()).isEqualTo("tool");
        assertThat(tool.path("tool_call_id").asString()).isEqualTo("call_1");
    }

    @Test
    void eachToolIsSentWithItsOwnDescriptionAndParameters() {
        List<String> bodies = new ArrayList<>();
        HttpTransport transport = (url, key, body) -> {
            bodies.add(body);
            return "{\"choices\":[{\"message\":{\"content\":\"ok\"}}]}";
        };
        FireworksModelClient client = new FireworksModelClient("the-key", transport, false, Path.of("unused"));
        Tool rebook = new Tool("rebook_to_flight", "Move to a later seat.",
                java.util.Map.of("type", "object", "properties",
                        java.util.Map.of("after", java.util.Map.of("type", "string"))));

        client.complete(new ModelRequest("reply/1", List.of(ChatMessage.user("I can't travel before 4pm.")),
                List.of(rebook)));

        JsonNode tools = Json.MAPPER.readTree(bodies.getFirst()).path("tools");
        assertThat(tools).hasSize(1);
        JsonNode function = tools.path(0).path("function");
        assertThat(function.path("name").asString()).isEqualTo("rebook_to_flight");
        assertThat(function.path("description").asString()).isEqualTo("Move to a later seat.");
        assertThat(function.path("parameters").path("properties").path("after").path("type").asString())
                .isEqualTo("string");
    }

    @Test
    void aTruncatedAnswerIsAFailedAnswer() {
        String truncated = "{\"choices\":[{\"finish_reason\":\"length\",\"message\":{\"content\":"
                + "\"I've moved you to the first flight after 16:00\",\"tool_calls\":[{\"id\":\"c1\","
                + "\"type\":\"function\",\"function\":{\"name\":\"rebook_to_flight\","
                + "\"arguments\":\"{\\\"after\\\":\\\"16:00\\\"}\"}}]}}]}";
        FireworksModelClient client = new FireworksModelClient(
                "the-key", (url, key, body) -> truncated, false, Path.of("unused"));

        assertThatThrownBy(() -> client.complete(new ModelRequest("reply/1",
                List.of(ChatMessage.user("I can't travel before 4pm.")), Investigator.TOOLS)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("length");
    }
}
