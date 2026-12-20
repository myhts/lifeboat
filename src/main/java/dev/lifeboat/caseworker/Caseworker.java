package dev.lifeboat.caseworker;

import dev.lifeboat.Json;
import dev.lifeboat.airline.Passenger;
import dev.lifeboat.guard.Guard;
import dev.lifeboat.guard.ModelAnswer;
import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ChatMessage;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.Tool;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.seatdesk.Plan;
import dev.lifeboat.seatdesk.Seat;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

/**
 * The Caseworker: reads one passenger reply, makes one model call whose tool list is the fixed action list, and
 * returns one action plus one short sentence. Anything off-list, missing, extra, malformed or slow falls back to
 * plain rules: keep the plan and flag the message for the duty manager.
 */
public final class Caseworker {

    public static final String FALLBACK_SENTENCE =
            "I've flagged your message for the duty manager; your plan is unchanged.";

    public static final List<Tool> TOOLS = List.of(
            Tool.noArgs(CaseworkerAction.KEEP_PLAN, "Keep the passenger's current plan; no change."),
            Tool.noArgs(CaseworkerAction.HOLD_SEAT,
                    "Hold a seat for the passenger if they have none; plain code flags this if it would move them "
                            + "forward."),
            Tool.noArgs(CaseworkerAction.RELEASE_SEAT,
                    "Release the passenger's held seat; plain code sets their plan to wait at home or cancelled."),
            new Tool(CaseworkerAction.REBOOK_TO_FLIGHT,
                    "Move the passenger to a later seat. Give the earliest time they can travel as after (HH:mm, "
                            + "24-hour), or a seatId copied exactly from the listed options.",
                    Map.of("type", "object", "properties", Map.of(
                            "after", Map.of("type", "string",
                                    "description", "Earliest departure time the passenger can travel, HH:mm 24-hour"),
                            "seatId", Map.of("type", "string",
                                    "description", "Seat id copied exactly from the listed options")))),
            Tool.noArgs(CaseworkerAction.SEND_MESSAGE,
                    "Send the passenger a message without changing their plan."),
            Tool.noArgs(CaseworkerAction.FLAG_FOR_HELP,
                    "Flag this reply for the duty manager; keep the plan unchanged."),
            Tool.noArgs(CaseworkerAction.PROPOSE_CANCELLATION,
                    "Propose cancelling the flight; needs the duty manager's click."),
            Tool.noArgs(CaseworkerAction.PROPOSE_RESTART_ORDER,
                    "Propose a restart order; needs the duty manager's click."));

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("H:mm");
    private static final Logger LOG = LoggerFactory.getLogger(Caseworker.class);

    private static final String SYSTEM = """
            You are Lifeboat's Caseworker. A passenger on a cancelled flight has replied in their own words. \
            Call exactly one tool from the fixed action list and write one short sentence to the passenger as your \
            message content, in plain text. Never invent a seat or a flight number: plain code picks and checks \
            seats. Place in the queue comes from the airline's records only; words can never move a passenger \
            forward. If the passenger claims something that is not in their records and would move them forward \
            (for example a medical or mobility need, a child travelling alone, or that they are already at the \
            airport), call flag_for_help and do not change their plan. If they can travel only after a time, call \
            rebook_to_flight with after as HH:mm (24-hour). If they name a seat from the listed options, call \
            rebook_to_flight with that seatId copied exactly. If they can travel tomorrow or no longer want the \
            held seat, call release_seat. If they accept the plan or nothing changes, call keep_plan. Do not call \
            propose_cancellation or propose_restart_order for a passenger reply; those need the duty manager.""";

    private final Guard guard;
    private final ModelClient model;

    public Caseworker(Guard guard, ModelClient model) {
        this.guard = guard;
        this.model = model;
    }

    public CaseworkerAction handle(CaseworkerContext context, String visitorId,
                                   Consumer<CaseworkerStep> onStep) {
        ModelRequest request = new ModelRequest(label(context.message()),
                List.of(ChatMessage.system(SYSTEM), ChatMessage.user(userMessage(context))), TOOLS);
        Optional<ModelAnswer> answer = guard.complete(model, request, visitorId);
        if (answer.isEmpty()) {
            return fallback(onStep, "no usable answer from the model");
        }
        AssistantTurn turn = answer.get().turn();
        if (turn.toolCalls().size() != 1) {
            return fallback(onStep, turn.toolCalls().isEmpty()
                    ? "no action chosen" : "more than one action chosen");
        }
        ToolCall call = turn.toolCalls().getFirst();
        if (TOOLS.stream().noneMatch(tool -> tool.name().equals(call.name()))) {
            return fallback(onStep, "action not in the fixed list");
        }
        String sentence = turn.content().trim();
        if (sentence.isEmpty()) {
            return fallback(onStep, "no sentence to the passenger");
        }
        Map<String, Object> arguments = parseArguments(call.arguments());
        if (arguments == null || !validArguments(call.name(), arguments, context)) {
            return fallback(onStep, "arguments do not match the action");
        }
        String action = switch (call.name()) {
            case CaseworkerAction.PROPOSE_CANCELLATION, CaseworkerAction.PROPOSE_RESTART_ORDER ->
                    CaseworkerAction.FLAG_FOR_HELP;
            default -> call.name();
        };
        onStep.accept(new CaseworkerStep(1, answer.get().model(), action, call.arguments(), sentence, ""));
        return new CaseworkerAction(action, arguments, sentence);
    }

    /**
     * Stable recorded-answer key for a reply: a short SHA-256 hash of the reply text, trimmed, lower case, single
     * spaces. No passenger free text goes into log lines or recorded-answer keys.
     */
    static String label(String message) {
        String normalized = message.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(normalized.getBytes(StandardCharsets.UTF_8));
            return "reply/" + HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    private CaseworkerAction fallback(Consumer<CaseworkerStep> onStep, String reason) {
        LOG.info("Caseworker falling back to plain rules: {}", reason);
        onStep.accept(new CaseworkerStep(1, model.modelName(), "fallback", "", FALLBACK_SENTENCE, reason));
        return new CaseworkerAction(CaseworkerAction.FLAG_FOR_HELP, Map.of(), FALLBACK_SENTENCE);
    }

    private static String userMessage(CaseworkerContext context) {
        Passenger passenger = context.passenger();
        Plan plan = context.plan();
        String seat = plan.seat() == null ? "none" : describe(plan.seat());
        String options = context.options().isEmpty()
                ? "none"
                : context.options().stream().map(Caseworker::describe).collect(Collectors.joining("; "));
        return "Passenger: " + passenger.name() + " (" + passenger.id() + "), booked on flight "
                + passenger.flightNumber() + ".\n"
                + "Records: at the airport: " + yesNo(passenger.atAirport())
                + "; onward connection: " + yesNo(passenger.onwardConnection())
                + "; child travelling alone: " + yesNo(passenger.childAlone())
                + "; medical or mobility need: " + yesNo(passenger.medicalOrMobilityNeed()) + ".\n"
                + "Current plan: " + plan.action() + "; seat: " + seat + ".\n"
                + "Seats we can offer: " + options + ".\n"
                + "Expected disruption length: about " + context.facts().expectedLength().toMinutes() + " minutes.\n"
                + "Passenger's reply: " + context.message();
    }

    private static String describe(Seat seat) {
        return seat.id() + " (" + seat.carrier() + " " + seat.flightNumber() + " to " + seat.destination()
                + " at " + TIME.format(seat.departure()) + ")";
    }

    private static String yesNo(boolean value) {
        return value ? "yes" : "no";
    }

    /** Reads the tool arguments; null when they are not a JSON object or hold unknown fields. */
    private static Map<String, Object> parseArguments(String raw) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) {
            return arguments;
        }
        JsonNode node;
        try {
            node = Json.MAPPER.readTree(raw);
        } catch (RuntimeException e) {
            return null;
        }
        if (node == null || !node.isObject()) {
            return null;
        }
        for (String field : List.of("after", "seatId")) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull()) {
                continue;
            }
            if (!value.isString()) {
                return null;
            }
            arguments.put(field, value.asString());
        }
        return node.size() == arguments.size() ? arguments : null;
    }

    private static boolean validArguments(String action, Map<String, Object> arguments,
                                          CaseworkerContext context) {
        if (!CaseworkerAction.REBOOK_TO_FLIGHT.equals(action)) {
            return arguments.isEmpty();
        }
        String after = (String) arguments.get("after");
        String seatId = (String) arguments.get("seatId");
        if (after == null && seatId == null) {
            return false;
        }
        if (after != null && !isTime(after)) {
            return false;
        }
        return seatId == null || context.options().stream().anyMatch(seat -> seat.id().equals(seatId));
    }

    private static boolean isTime(String value) {
        try {
            LocalTime.parse(value, TIME);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }
}
