package dev.lifeboat.caseworker;

/**
 * One step the Caseworker took, kept for the operations screen.
 *
 * @param number    the model step (always 1: the Caseworker makes one call)
 * @param model     the model that answered: "auto" when live, "recorded" in recorded mode
 * @param tool      the action chosen, or "fallback" when plain rules carried on
 * @param arguments the action's arguments as the model sent them
 * @param result    the short sentence to the passenger
 * @param thought   why plain rules carried on, or empty on a model step
 */
public record CaseworkerStep(int number, String model, String tool, String arguments, String result,
                             String thought) {
}
