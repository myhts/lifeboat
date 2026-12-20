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

    public boolean isHeld(String seatId) {
        return heldBySeat.containsKey(seatId);
    }

    public Optional<Seat> seatOf(String passengerId) {
        return Optional.ofNullable(seatByPassenger.get(passengerId));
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
