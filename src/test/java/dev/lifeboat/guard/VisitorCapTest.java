package dev.lifeboat.guard;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.RecordedModelClient;
import dev.lifeboat.replay.ReplayClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VisitorCapTest {

    private static final class MutableClock extends Clock {
        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private static final class LiveClient implements ModelClient {
        private final AtomicInteger calls = new AtomicInteger();

        @Override
        public AssistantTurn complete(ModelRequest request) {
            calls.incrementAndGet();
            return AssistantTurn.text("live");
        }

        @Override
        public String modelName() {
            return "auto";
        }

        @Override
        public boolean live() {
            return true;
        }
    }

    private final ReplayClock scenarioClock = new ReplayClock(LocalDateTime.of(2027, 3, 1, 9, 0));
    private final MutableClock wallClock = new MutableClock(Instant.parse("2027-03-01T09:00:00Z"));
    private final ModelRequest request = new ModelRequest("reply/hello", List.of(), List.of());
    private final ModelRequest unknown = new ModelRequest("reply/unknown", List.of(), List.of());
    private final ModelClient recorded = new RecordedModelClient(
            Map.of("reply/hello", AssistantTurn.text("recorded")));
    private final LiveClient live = new LiveClient();
    private final Caps caps = new Caps(wallClock);
    private final Guard guard = new Guard(scenarioClock, Duration.ofSeconds(1), caps, recorded);

    private void exhaustVisitor(String visitor) {
        for (int i = 0; i < Caps.VISITOR_CAP; i++) {
            assertThat(guard.complete(live, request, visitor)).isPresent();
        }
    }

    private void exhaustDay(int firstVisitor) {
        for (int v = 0; v < Caps.DAILY_CAP / Caps.VISITOR_CAP; v++) {
            exhaustVisitor("day-" + firstVisitor + "-" + v);
        }
    }

    @Test
    void theCallAfterTheVisitorCapFallsToRules() {
        exhaustVisitor("A");
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP);

        Optional<ModelAnswer> overCap = guard.complete(live, request, "A");

        assertThat(overCap).isEmpty();
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP);
        assertThat(guard.complete(live, request, "B")).isPresent();
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP + 1);
    }

    @Test
    void theCallAfterTheDailyCapUsesRecordedAnswersOrRulesAndEmitsOneCapEvent() {
        AtomicInteger capEvents = new AtomicInteger();
        caps.onDailyCap(capEvents::incrementAndGet);
        exhaustDay(0);
        assertThat(live.calls.get()).isEqualTo(Caps.DAILY_CAP);
        assertThat(capEvents.get()).isZero();

        Optional<ModelAnswer> recordedAnswer = guard.complete(live, request, "next-visitor");
        Optional<ModelAnswer> noRecordedAnswer = guard.complete(live, unknown, "next-visitor");
        Optional<ModelAnswer> again = guard.complete(live, request, "next-visitor");

        assertThat(live.calls.get()).isEqualTo(Caps.DAILY_CAP);
        assertThat(recordedAnswer).isPresent();
        assertThat(recordedAnswer.get().turn().content()).isEqualTo("recorded");
        assertThat(recordedAnswer.get().model()).isEqualTo("recorded");
        assertThat(noRecordedAnswer).isEmpty();
        assertThat(again).isPresent();
        assertThat(capEvents.get()).isEqualTo(1);
    }

    @Test
    void aNewDayResetsTheTotal() {
        AtomicInteger capEvents = new AtomicInteger();
        caps.onDailyCap(capEvents::incrementAndGet);
        exhaustDay(0);
        Optional<ModelAnswer> over = guard.complete(live, request, "over");
        assertThat(over).isPresent();
        assertThat(over.get().model()).isEqualTo("recorded");
        assertThat(capEvents.get()).isEqualTo(1);

        wallClock.advance(Duration.ofDays(1));

        assertThat(guard.complete(live, request, "fresh")).isPresent();
        assertThat(live.calls.get()).isEqualTo(Caps.DAILY_CAP + 1);
        exhaustDay(1);
        Optional<ModelAnswer> overAgain = guard.complete(live, request, "over-again");
        assertThat(overAgain).isPresent();
        assertThat(overAgain.get().model()).isEqualTo("recorded");
        assertThat(live.calls.get()).isEqualTo(2 * Caps.DAILY_CAP);
        assertThat(capEvents.get()).isEqualTo(2);
    }

    @Test
    void dailyCapReachedSurvivesUntilTheWallClockDayChanges() {
        assertThat(caps.dailyCapReached()).isFalse();
        exhaustDay(0);
        assertThat(caps.dailyCapReached()).isTrue();

        wallClock.advance(Duration.ofDays(1));
        assertThat(caps.dailyCapReached()).isFalse();
    }

    @Test
    void recordedModeDoesNotCountAgainstTheCaps() {
        RecordedModelClient recordedOnly = new RecordedModelClient(
                Map.of("reply/hello", AssistantTurn.text("recorded")));
        Guard recordedGuard = new Guard(scenarioClock, Duration.ofSeconds(1), caps, recorded);

        for (int i = 0; i < Caps.DAILY_CAP + 100; i++) {
            assertThat(recordedGuard.complete(recordedOnly, request, "A")).isPresent();
        }

        exhaustVisitor("A");
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP);
        assertThat(guard.complete(live, request, "A")).isEmpty();
    }
}
