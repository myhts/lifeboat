package dev.lifeboat.investigator;

import dev.lifeboat.Json;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Calls Fireworks at {@code /inference/v1/chat/completions} with model {@code auto}. When recording is on, every
 * answer is saved under its call label so recorded mode can play it back.
 */
public final class FireworksModelClient implements ModelClient {

    public static final String URL = "https://api.fireworks.ai/inference/v1/chat/completions";
    public static final String MODEL = "auto";

    private static final Map<String, String> TOOL_DESCRIPTIONS = Map.of(
            "probe_booking_system", "Check whether the airline's booking system responds.",
            "probe_backup", "Check what the airline's backup booking system is doing.",
            "probe_other_airlines", "Check whether other airlines are flying normally.");

    private final String apiKey;
    private final HttpTransport transport;
    private final boolean record;
    private final Path recordFile;
    private final Map<String, AssistantTurn> recorded;

    public FireworksModelClient(String apiKey, HttpTransport transport, boolean record, Path recordFile) {
        this.apiKey = apiKey;
        this.transport = transport;
        this.record = record;
        this.recordFile = recordFile;
        this.recorded = new LinkedHashMap<>();
        if (record && Files.exists(recordFile)) {
            recorded.putAll(Json.MAPPER.readValue(recordFile, new TypeReference<>() {
            }));
        }
    }

    public static HttpTransport httpClient() {
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
        return (url, apiKey, body) -> {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            try {
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() / 100 != 2) {
                    throw new IllegalStateException("Fireworks answered " + response.statusCode());
                }
                return response.body();
            } catch (IOException e) {
                throw new IllegalStateException("Fireworks call failed", e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Fireworks call interrupted", e);
            }
        };
    }

    @Override
    public String modelName() {
        return MODEL;
    }

    @Override
    public AssistantTurn complete(ModelRequest request) {
        AssistantTurn turn = parse(transport.post(URL, apiKey, body(request)));
        if (record) {
            synchronized (recorded) {
                recorded.put(request.label(), turn);
                save();
            }
        }
        return turn;
    }

    private String body(ModelRequest request) {
        ObjectNode root = Json.MAPPER.createObjectNode();
        root.put("model", MODEL);
        ArrayNode messages = root.putArray("messages");
        for (ChatMessage message : request.messages()) {
            ObjectNode node = messages.addObject();
            node.put("role", message.role());
            node.put("content", message.content());
            if (!message.toolCalls().isEmpty()) {
                ArrayNode calls = node.putArray("tool_calls");
                for (ToolCall call : message.toolCalls()) {
                    ObjectNode callNode = calls.addObject();
                    callNode.put("id", call.id());
                    callNode.put("type", "function");
                    ObjectNode function = callNode.putObject("function");
                    function.put("name", call.name());
                    function.put("arguments", call.arguments());
                }
            }
            if (message.toolCallId() != null) {
                node.put("tool_call_id", message.toolCallId());
            }
        }
        ArrayNode tools = root.putArray("tools");
        for (String name : request.toolNames()) {
            ObjectNode tool = tools.addObject();
            tool.put("type", "function");
            ObjectNode function = tool.putObject("function");
            function.put("name", name);
            function.put("description", TOOL_DESCRIPTIONS.getOrDefault(name, name));
            ObjectNode parameters = function.putObject("parameters");
            parameters.put("type", "object");
            parameters.putObject("properties");
        }
        root.put("tool_choice", "auto");
        return Json.MAPPER.writeValueAsString(root);
    }

    private static AssistantTurn parse(String response) {
        JsonNode message = Json.MAPPER.readTree(response).path("choices").path(0).path("message");
        List<ToolCall> calls = new ArrayList<>();
        for (JsonNode call : message.path("tool_calls")) {
            JsonNode function = call.path("function");
            calls.add(new ToolCall(call.path("id").asString(""),
                    function.path("name").asString(""),
                    function.path("arguments").asString("{}")));
        }
        JsonNode content = message.path("content");
        return new AssistantTurn(content.isString() ? content.asString() : "", calls);
    }

    private void save() {
        try {
            Path parent = recordFile.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Json.MAPPER.writerWithDefaultPrettyPrinter().writeValue(recordFile, recorded);
        } catch (IOException e) {
            throw new IllegalStateException("could not write " + recordFile, e);
        }
    }
}
