package dev.lifeboat.investigator;

/** The seam for a model: Fireworks when live, saved answers in recorded mode. */
@FunctionalInterface
public interface ModelClient {

    AssistantTurn complete(ModelRequest request);

    /** The model name shown on the operations screen for each step. */
    default String modelName() {
        return "unknown";
    }
}
