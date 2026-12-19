package dev.lifeboat.seatdesk;

import dev.lifeboat.facts.DisruptionFacts;
import java.time.LocalDateTime;

/** One message issued to one passenger. */
public record Message(String passengerId, Plan.Action action, String text, LocalDateTime issuedAt,
                      DisruptionFacts facts) {
}
