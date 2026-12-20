package dev.lifeboat.investigator;

/**
 * One step the Investigator took, kept for the operations screen.
 *
 * @param number    which model step (1 to 5)
 * @param model     the model that answered: "auto" when live, "recorded" in recorded mode
 * @param tool      the tool probed, or "answer" for the final facts
 * @param arguments the tool arguments
 * @param result    what the probe found, or the facts as one sentence for the answer step
 * @param thought   anything the model said alongside the call
 */
public record InvestigatorStep(int number, String model, String tool, String arguments, String result,
                               String thought) {
}
