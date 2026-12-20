package dev.lifeboat.caseworker;

import java.util.Map;

/**
 * One action from the fixed list, its arguments and the one short sentence shown to the passenger. The sentence
 * is display text only; plain code (the Seat desk) applies the action (ADR 0011).
 */
public record CaseworkerAction(String name, Map<String, Object> arguments, String sentence) {

    public static final String KEEP_PLAN = "keep_plan";
    public static final String HOLD_SEAT = "hold_seat";
    public static final String RELEASE_SEAT = "release_seat";
    public static final String REBOOK_TO_FLIGHT = "rebook_to_flight";
    public static final String SEND_MESSAGE = "send_message";
    public static final String FLAG_FOR_HELP = "flag_for_help";
    public static final String PROPOSE_CANCELLATION = "propose_cancellation";
    public static final String PROPOSE_RESTART_ORDER = "propose_restart_order";

    public CaseworkerAction {
        arguments = arguments == null ? Map.of() : Map.copyOf(arguments);
        sentence = sentence == null ? "" : sentence;
    }
}
