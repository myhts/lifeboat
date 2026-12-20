package dev.lifeboat.model;

/** The seam for a model: Fireworks when live, saved answers in recorded mode. */
@FunctionalInterface
public interface ModelClient {

    AssistantTurn complete(ModelRequest request);

    /** The model name shown on the operations screen for each step. */
    default String modelName() {
        return "unknown";
    }

    /** True only for the client that makes live HTTP calls, so the Guard's caps count live calls and no others. */
    default boolean live() {
        return false;
    }
}
