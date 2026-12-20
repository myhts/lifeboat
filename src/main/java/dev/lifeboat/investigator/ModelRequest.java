package dev.lifeboat.investigator;

import java.util.List;

/**
 * One call to a model.
 *
 * @param label     stable name for this call, used to save and replay recorded answers
 * @param toolNames the tools the model may call, by name
 */
public record ModelRequest(String label, List<ChatMessage> messages, List<String> toolNames) {

    public ModelRequest {
        messages = List.copyOf(messages);
        toolNames = List.copyOf(toolNames);
    }
}
