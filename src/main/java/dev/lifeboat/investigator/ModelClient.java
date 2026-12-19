package dev.lifeboat.investigator;

/** The seam for a model: Fireworks when live, saved answers in recorded mode. */
@FunctionalInterface
public interface ModelClient {

    AssistantTurn complete(ModelRequest request);
}
