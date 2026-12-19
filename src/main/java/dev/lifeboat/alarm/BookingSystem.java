package dev.lifeboat.alarm;

/** The seam for the airline's booking system; the fake one is all this build has. */
public interface BookingSystem {

    /** Makes one booking-system call; throws when the system is down. */
    void check();
}
