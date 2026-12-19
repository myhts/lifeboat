package dev.lifeboat.seatdesk;

import java.time.LocalDateTime;

/** One seat: on one of our later flights (carrier ZZ) or an invented seat on another airline. */
public record Seat(String id, String carrier, String flightNumber, String destination, LocalDateTime departure) {
}
