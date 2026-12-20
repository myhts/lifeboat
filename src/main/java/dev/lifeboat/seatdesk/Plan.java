package dev.lifeboat.seatdesk;

import java.time.LocalDateTime;

/** What one passenger should do next, with the time of the next update. */
public record Plan(String passengerId, Action action, Seat seat, LocalDateTime nextUpdateAt) {

    public enum Action { COME, WAIT_AT_HOME, CANCELLED, TRAVEL_LATER }
}
