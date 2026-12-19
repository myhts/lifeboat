package dev.lifeboat.plan;

import dev.lifeboat.facts.DisruptionFacts;
import java.util.List;

/** A planner that plans nothing. */
public final class EmptyPassengerPlanner implements PassengerPlanner {

    @Override
    public List<PassengerPlan> plan(DisruptionFacts facts) {
        return List.of();
    }
}
