package dev.lifeboat.investigator;

import dev.lifeboat.facts.DisruptionFacts;
import java.util.List;

/** Plain code turns the Investigator's five facts into the one sentence the operations screen shows. */
public final class FactsSentence {

    private FactsSentence() {
    }

    public static String of(DisruptionFacts facts) {
        List<String> grounded = facts.groundedFlights().stream().sorted().toList();
        String flights = grounded.isEmpty()
                ? "no flights grounded"
                : "grounded flights " + String.join(", ", grounded);
        long minutes = facts.expectedLength().toMinutes();
        String length = minutes % 60 == 0 ? (minutes / 60) + " hours" : minutes + " minutes";
        return "The disruption is expected to last about " + length
                + " (" + facts.lengthConfidence().name().toLowerCase() + " confidence), with " + flights
                + ", other airlines " + (facts.otherAirlinesHit() ? "affected" : "not affected")
                + ", our own systems " + (facts.ownSystemsWorking() ? "working" : "not working")
                + ", and the airline " + (facts.airlineAtFault() ? "at fault" : "not at fault") + ".";
    }
}
