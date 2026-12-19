package dev.lifeboat.plan;

import dev.lifeboat.facts.DisruptionFacts;
import java.util.List;

/** Ranks the passengers, finds seats and works out a plan for each. Slice 3 builds it. */
public interface PassengerPlanner {

    /** A plan for each passenger, given the five facts. */
    List<PassengerPlan> plan(DisruptionFacts facts);
}
