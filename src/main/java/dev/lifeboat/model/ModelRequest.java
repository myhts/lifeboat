package dev.lifeboat.model;

import java.util.List;

/**
 * One call to a model.
 *
 * @param label    stable name for this call, used to save and replay recorded answers
 * @param tools    the tools the model may call, owned by the agent that makes the call
 */
public record ModelRequest(String label, List<ChatMessage> messages, List<Tool> tools) {

    public ModelRequest {
        messages = List.copyOf(messages);
        tools = List.copyOf(tools);
    }

    /** The names of the tools the model may call; the Guard refuses any other tool call. */
    public List<String> toolNames() {
        return tools.stream().map(Tool::name).toList();
    }
}
