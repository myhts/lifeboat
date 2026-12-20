package dev.lifeboat.investigator;

import java.util.List;

/** What the model answered: some text, some tool calls, or both. */
public record AssistantTurn(String content, List<ToolCall> toolCalls) {

    public AssistantTurn {
        content = content == null ? "" : content;
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public static AssistantTurn text(String content) {
        return new AssistantTurn(content, List.of());
    }

    public boolean hasToolCalls() {
        return !toolCalls.isEmpty();
    }
}
