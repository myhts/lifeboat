package dev.lifeboat.facts;

/** A fact reader that learns nothing: the facts after an update are the facts before it. */
public final class EmptyFactReader implements FactReader {

    @Override
    public DisruptionFacts read(String update, DisruptionFacts current) {
        return current;
    }
}
