package dev.lifeboat.investigator;

import dev.lifeboat.alarm.BookingSystem;
import dev.lifeboat.facts.DisruptionFacts;
import dev.lifeboat.guard.Caps;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.guard.ModelAnswer;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ChatMessage;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.Tool;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.replay.ReplayUpdate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Investigator: reads an update, probes the booking system, the backup and other airlines in a loop of at most
 * five steps, then returns the five facts and confidence as checked JSON. Plain rules fill the facts on any failure.
 */
public final class Investigator {

    public static final List<Tool> TOOLS = List.of(
            Tool.noArgs("probe_booking_system", "Check whether the airline's booking system responds."),
            Tool.noArgs("probe_backup", "Check what the airline's backup booking system is doing."),
            Tool.noArgs("probe_other_airlines", "Check whether other airlines are flying normally."));
    static final int MAX_STEPS = 5;
    private static final Logger LOG = LoggerFactory.getLogger(Investigator.class);

    private static final String SYSTEM = """
            You are Lifeboat's Investigator. Read the airline's update, use the tools to check the booking system, \
            the backup and other airlines, then answer with JSON only: {"groundedFlights":["ZZ101"],\
            "expectedLengthMinutes":360,"lengthConfidence":"UNKNOWN|LOW|MEDIUM|HIGH","otherAirlinesHit":false,\
            "ownSystemsWorking":false,"airlineAtFault":false}. \
            Facts so far are the facts you already found. Keep each fact from facts so far unless this update or a \
            probe result gives a reason to change it. groundedFlights must list every flight number the update \
            says is grounded, copied exactly; leave it empty only if the update names none. Use the expected \
            length and confidence stated in the update (UNKNOWN if it gives none). airlineAtFault is true only \
            when the airline's own failure caused the disruption; an outage at a supplier such as a cloud \
            provider is not the airline's fault. Use at most five steps.""";

    private final Guard guard;
    private final ModelClient model;
    private final BookingSystem bookingSystem;
    private volatile DisruptionFacts current = DisruptionFacts.none();

    public Investigator(Guard guard, ModelClient model, BookingSystem bookingSystem) {
        this.guard = guard;
        this.model = model;
        this.bookingSystem = bookingSystem;
    }

    /** The facts last written by the Investigator. */
    public DisruptionFacts facts() {
        return current;
    }

    /** Forgets the facts from a previous run. */
    public void reset() {
        current = DisruptionFacts.none();
    }

    public DisruptionFacts investigate(ReplayUpdate update, DisruptionFacts factsSoFar, String visitorId,
                                       Consumer<InvestigatorStep> onStep) {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(SYSTEM));
        messages.add(ChatMessage.user("Update: " + update.text() + "\nFacts so far: " + factsSoFar));
        for (int step = 1; step <= MAX_STEPS; step++) {
            ModelRequest request = new ModelRequest(
                    update.id() + "/step-" + step, List.copyOf(messages), TOOLS);
            Optional<ModelAnswer> answer = guard.complete(model, request, visitorId, Caps.Kind.REPLAY);
            if (answer.isEmpty()) {
                return fallback(update, "no answer from the model", false);
            }
            AssistantTurn turn = answer.get().turn();
            if (turn.hasToolCalls()) {
                messages.add(ChatMessage.assistant(turn));
                for (ToolCall call : turn.toolCalls()) {
                    String result = probe(call.name(), update);
                    onStep.accept(new InvestigatorStep(step, answer.get().model(), call.name(), call.arguments(),
                            result, turn.content()));
                    messages.add(ChatMessage.tool(call.id(), result));
                }
                continue;
            }
            Optional<DisruptionFacts> facts = FactsParser.parse(turn.content());
            if (facts.isPresent()) {
                onStep.accept(new InvestigatorStep(step, answer.get().model(), "answer", "",
                        FactsSentence.of(facts.get()), turn.content()));
                current = facts.get();
                return current;
            }
            return fallback(update, "unparseable JSON answer", true);
        }
        return fallback(update, "step cap reached after " + MAX_STEPS + " steps", false);
    }

    private String probe(String tool, ReplayUpdate update) {
        return switch (tool) {
            case "probe_booking_system" -> {
                try {
                    bookingSystem.check();
                    yield "The booking system is working.";
                } catch (RuntimeException e) {
                    yield "The booking system is down.";
                }
            }
            case "probe_backup" -> update.backup();
            case "probe_other_airlines" -> update.otherAirlines();
            default -> "Unknown tool: " + tool;
        };
    }

    private DisruptionFacts fallback(ReplayUpdate update, String reason, boolean warn) {
        if (warn) {
            LOG.warn("Investigator falling back to rules for update {}: {}", update.id(), reason);
        } else {
            LOG.info("Investigator falling back to rules for update {}: {}", update.id(), reason);
        }
        current = update.facts();
        return current;
    }
}
