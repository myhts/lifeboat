package dev.lifeboat.guard;

import dev.lifeboat.model.AssistantTurn;

/** An answer the Guard accepted, with the model name that produced it: "auto" live, "recorded" after the cap. */
public record ModelAnswer(AssistantTurn turn, String model) {
}
