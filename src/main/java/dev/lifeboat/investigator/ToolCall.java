package dev.lifeboat.investigator;

/** One tool call the model asked for. */
public record ToolCall(String id, String name, String arguments) {
}
