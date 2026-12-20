package dev.lifeboat.investigator;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.Json;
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
}
