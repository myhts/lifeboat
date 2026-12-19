package dev.lifeboat.facts;

/** Reads one update about a disruption and fills in the five facts. Slice 2 builds the agent behind it. */
public interface FactReader {

    /** Returns the five facts as they stand after this update, starting from the facts known before it. */
    DisruptionFacts read(String update, DisruptionFacts current);
}
