package dev.lifeboat.plan;

/** One passenger's plan. Slice 3 adds the held seat and what the passenger is owed. */
public record PassengerPlan(String passengerId, Instruction instruction) {
}
