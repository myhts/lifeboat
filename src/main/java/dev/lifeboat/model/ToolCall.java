package dev.lifeboat.model;

/** One tool call the model asked for. */
public record ToolCall(String id, String name, String arguments) {
}
