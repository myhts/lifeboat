package dev.lifeboat.seatdesk;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** The held seats: written only by the Seat desk. No seat is ever held twice. */
public final class SeatBook {

    private final Map<String, Seat> heldBySeat = new LinkedHashMap<>();
    private final Map<String, Seat> seatByPassenger = new LinkedHashMap<>();

    public boolean hold(Seat seat, String passengerId) {
        if (heldBySeat.containsKey(seat.id()) || seatByPassenger.containsKey(passengerId)) {
            return false;
        }
        heldBySeat.put(seat.id(), seat);
        seatByPassenger.put(passengerId, seat);
        return true;
    }

    /** Frees the passenger's held seat, if they have one. */
    public Optional<Seat> release(String passengerId) {
        Seat seat = seatByPassenger.remove(passengerId);
        if (seat == null) {
            return Optional.empty();
        }
        heldBySeat.remove(seat.id());
        return Optional.of(seat);
    }

    public boolean isHeld(String seatId) {
        return heldBySeat.containsKey(seatId);
    }

    public Optional<Seat> seatOf(String passengerId) {
        return Optional.ofNullable(seatByPassenger.get(passengerId));
    }

    /** Who holds this seat, if anyone. */
    public Optional<String> holderOf(String seatId) {
        if (!heldBySeat.containsKey(seatId)) {
            return Optional.empty();
        }
        return seatByPassenger.entrySet().stream()
                .filter(entry -> entry.getValue().id().equals(seatId))
                .map(java.util.Map.Entry::getKey)
                .findFirst();
    }

    public int heldOnFlight(String flightNumber) {
        return (int) heldBySeat.values().stream()
                .filter(seat -> seat.flightNumber().equals(flightNumber))
                .count();
    }

    /** Releases every held seat for a fresh run. */
    public void clear() {
        heldBySeat.clear();
        seatByPassenger.clear();
    }
}
