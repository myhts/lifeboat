package dev.lifeboat.alarm;

/** A fake booking system whose health the replay sets. */
public final class FakeBookingSystem implements BookingSystem {

    private volatile boolean healthy = true;

    public void setHealthy(boolean healthy) {
        this.healthy = healthy;
    }

    @Override
    public void check() {
        if (!healthy) {
            throw new IllegalStateException("booking system unavailable");
        }
    }
}
