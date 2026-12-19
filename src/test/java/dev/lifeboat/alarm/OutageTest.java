package dev.lifeboat.alarm;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.replay.ReplayScript;
import dev.lifeboat.replay.ReplayUpdate;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class OutageTest {

    @Test
    void replayOneFailuresOpenTheBreakerAndStartTakeoverOnce() {
        FakeBookingSystem bookingSystem = new FakeBookingSystem();
        AtomicInteger takeovers = new AtomicInteger();
        Alarm alarm = new Alarm(bookingSystem, takeovers::incrementAndGet);
        ReplayScript replay = ReplayScript.load("/replay/replay1.json");

        for (ReplayUpdate update : replay.updates()) {
            bookingSystem.setHealthy(update.bookingSystemHealthy());
            alarm.check();
        }

        assertThat(alarm.state()).isEqualTo("OPEN");
        assertThat(takeovers.get()).isEqualTo(1);
    }

    @Test
    void aHealthyBookingSystemKeepsTheBreakerClosed() {
        FakeBookingSystem bookingSystem = new FakeBookingSystem();
        AtomicInteger takeovers = new AtomicInteger();
        Alarm alarm = new Alarm(bookingSystem, takeovers::incrementAndGet);

        bookingSystem.setHealthy(true);
        alarm.check();
        alarm.check();
        alarm.check();

        assertThat(alarm.state()).isEqualTo("CLOSED");
        assertThat(takeovers.get()).isZero();
    }
}
