package dev.lifeboat.airline;

import java.time.LocalDateTime;

/**
 * One flight of the invented airline on its service day.
 *
 * @param lastOfDay true when no later flight on the same route leaves that day (a ranking factor)
 */
public record Flight(
        String number,
        String origin,
        String destination,
        LocalDateTime departure,
        LocalDateTime arrival,
        int seats,
        boolean lastOfDay) {
}
