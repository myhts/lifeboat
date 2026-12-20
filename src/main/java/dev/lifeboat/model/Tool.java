package dev.lifeboat.model;

import java.util.Map;

/**
 * One tool an agent lets the model call: a name, a plain description and the JSON-schema object for its
 * arguments. Each agent owns its tools and passes them in its {@link ModelRequest}; the model client only
 * serializes them.
 */
public record Tool(String name, String description, Map<String, Object> parameters) {

    public Tool {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("tool name must not be blank");
        }
        description = description == null ? "" : description;
        parameters = parameters == null ? Map.of("type", "object", "properties", Map.of()) : Map.copyOf(parameters);
    }

    /** A tool that takes no arguments. */
    public static Tool noArgs(String name, String description) {
        return new Tool(name, description, Map.of("type", "object", "properties", Map.of()));
    }
}
