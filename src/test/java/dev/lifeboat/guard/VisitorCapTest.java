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
import java.util.ArrayList;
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
    private final ModelRequest reply = new ModelRequest("reply/hello", List.of(), List.of());
    private final ModelRequest unknownReply = new ModelRequest("reply/unknown", List.of(), List.of());
    private final ModelRequest replay = new ModelRequest("u01/step-1", List.of(), List.of());
    private final ModelClient recorded = new RecordedModelClient(Map.of(
            "reply/hello", AssistantTurn.text("recorded reply"),
            "u01/step-1", AssistantTurn.text("recorded replay")));
    private final LiveClient live = new LiveClient();
    private final Caps caps = new Caps(wallClock);
    private final Guard guard = new Guard(scenarioClock, Duration.ofSeconds(1), caps, recorded);

    private void exhaustVisitorReplies(String visitor) {
        for (int i = 0; i < Caps.VISITOR_CAP; i++) {
            assertThat(guard.complete(live, reply, visitor, Caps.Kind.REPLY)).isPresent();
        }
    }

    private void exhaustReplies(int firstVisitor) {
        int visitors = Caps.REPLY_DAILY_CAP / Caps.VISITOR_CAP;
        for (int v = 0; v < visitors; v++) {
            exhaustVisitorReplies("reply-" + firstVisitor + "-" + v);
        }
    }

    private void exhaustReplays() {
        for (int i = 0; i < Caps.REPLAY_DAILY_CAP; i++) {
            assertThat(guard.complete(live, replay, "anyone", Caps.Kind.REPLAY)).isPresent();
        }
    }

    @Test
    void theVisitorCapCountsCaseworkerRepliesOnly() {
        exhaustVisitorReplies("A");
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP);

        Optional<ModelAnswer> overCap = guard.complete(live, reply, "A", Caps.Kind.REPLY);

        assertThat(overCap).isEmpty();
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP);
        assertThat(guard.complete(live, reply, "B", Caps.Kind.REPLY)).isPresent();
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP + 1);
        // A replay call by the same visitor is not a reply and does not count against the visitor cap.
        assertThat(guard.complete(live, replay, "A", Caps.Kind.REPLAY)).isPresent();
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP + 2);
        assertThat(guard.complete(live, replay, "A", Caps.Kind.REPLAY)).isPresent();
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP + 3);
    }

    @Test
    void theReplayDailyCapStopsReplayCallsAt100AndLeavesRepliesLive() {
        List<String> capEvents = new ArrayList<>();
        caps.onDailyCap((kind, limit) -> capEvents.add(kind.label() + ":" + limit));
        exhaustReplays();
        assertThat(live.calls.get()).isEqualTo(Caps.REPLAY_DAILY_CAP);
        assertThat(capEvents).isEmpty();

        Optional<ModelAnswer> recordedReplay = guard.complete(live, replay, "anyone", Caps.Kind.REPLAY);
        Optional<ModelAnswer> unknownReplay = guard.complete(live,
                new ModelRequest("u01/step-9", List.of(), List.of()), "anyone", Caps.Kind.REPLAY);
        Optional<ModelAnswer> replyStillLive = guard.complete(live, reply, "visitor", Caps.Kind.REPLY);

        assertThat(live.calls.get()).isEqualTo(Caps.REPLAY_DAILY_CAP + 1);
        assertThat(recordedReplay).isPresent();
        assertThat(recordedReplay.get().turn().content()).isEqualTo("recorded replay");
        assertThat(recordedReplay.get().model()).isEqualTo("recorded");
        assertThat(unknownReplay).isEmpty();
        assertThat(replyStillLive).isPresent();
        assertThat(replyStillLive.get().model()).isEqualTo("auto");
        assertThat(capEvents).containsExactly("replay:100");
        assertThat(caps.reached()).isEqualTo(new Caps.Reached(Caps.Kind.REPLAY, Caps.REPLAY_DAILY_CAP));
    }

    @Test
    void theReplyDailyCapStopsReplyCallsAt200AndEmitsOneCapEvent() {
        List<String> capEvents = new ArrayList<>();
        caps.onDailyCap((kind, limit) -> capEvents.add(kind.label() + ":" + limit));
        exhaustReplies(0);
        assertThat(live.calls.get()).isEqualTo(Caps.REPLY_DAILY_CAP);
        assertThat(capEvents).isEmpty();

        Optional<ModelAnswer> recordedReply = guard.complete(live, reply, "next-visitor", Caps.Kind.REPLY);
        Optional<ModelAnswer> noRecordedAnswer =
                guard.complete(live, unknownReply, "next-visitor", Caps.Kind.REPLY);
        Optional<ModelAnswer> again = guard.complete(live, reply, "next-visitor", Caps.Kind.REPLY);
        Optional<ModelAnswer> replayStillLive = guard.complete(live, replay, "anyone", Caps.Kind.REPLAY);

        assertThat(live.calls.get()).isEqualTo(Caps.REPLY_DAILY_CAP + 1);
        assertThat(recordedReply).isPresent();
        assertThat(recordedReply.get().turn().content()).isEqualTo("recorded reply");
        assertThat(recordedReply.get().model()).isEqualTo("recorded");
        assertThat(noRecordedAnswer).isEmpty();
        assertThat(again).isPresent();
        assertThat(replayStillLive).isPresent();
        assertThat(replayStillLive.get().model()).isEqualTo("auto");
        assertThat(capEvents).containsExactly("reply:200");
        assertThat(caps.reached()).isEqualTo(new Caps.Reached(Caps.Kind.REPLY, Caps.REPLY_DAILY_CAP));
    }

    @Test
    void aNewDayResetsBothTotals() {
        List<String> capEvents = new ArrayList<>();
        caps.onDailyCap((kind, limit) -> capEvents.add(kind.label() + ":" + limit));
        exhaustReplays();
        exhaustReplies(0);
        Optional<ModelAnswer> overReplay = guard.complete(live, replay, "anyone", Caps.Kind.REPLAY);
        Optional<ModelAnswer> overReply = guard.complete(live, reply, "over", Caps.Kind.REPLY);
        assertThat(overReplay).isPresent();
        assertThat(overReplay.get().model()).isEqualTo("recorded");
        assertThat(overReply).isPresent();
        assertThat(overReply.get().model()).isEqualTo("recorded");
        assertThat(capEvents).containsExactly("replay:100", "reply:200");

        wallClock.advance(Duration.ofDays(1));

        assertThat(guard.complete(live, replay, "fresh", Caps.Kind.REPLAY)).isPresent();
        assertThat(guard.complete(live, reply, "fresh", Caps.Kind.REPLY)).isPresent();
        assertThat(live.calls.get()).isEqualTo(Caps.REPLAY_DAILY_CAP + Caps.REPLY_DAILY_CAP + 2);
        exhaustReplays();
        exhaustReplies(1);
        assertThat(guard.complete(live, replay, "over-again", Caps.Kind.REPLAY)).isPresent();
        assertThat(guard.complete(live, reply, "over-again", Caps.Kind.REPLY)).isPresent();
        assertThat(live.calls.get()).isEqualTo(2 * (Caps.REPLAY_DAILY_CAP + Caps.REPLY_DAILY_CAP));
        assertThat(capEvents).containsExactly("replay:100", "reply:200", "replay:100", "reply:200");
    }

    @Test
    void dailyCapReachedSurvivesUntilTheWallClockDayChanges() {
        assertThat(caps.dailyCapReached()).isFalse();
        assertThat(caps.reached()).isNull();
        exhaustReplays();
        assertThat(caps.dailyCapReached()).isTrue();

        wallClock.advance(Duration.ofDays(1));
        assertThat(caps.dailyCapReached()).isFalse();
        assertThat(caps.reached()).isNull();
    }

    @Test
    void recordedModeDoesNotCountAgainstTheCaps() {
        RecordedModelClient recordedOnly = new RecordedModelClient(
                Map.of("reply/hello", AssistantTurn.text("recorded")));
        Guard recordedGuard = new Guard(scenarioClock, Duration.ofSeconds(1), caps, recorded);

        for (int i = 0; i < Caps.REPLY_DAILY_CAP + 100; i++) {
            assertThat(recordedGuard.complete(recordedOnly, reply, "A", Caps.Kind.REPLY)).isPresent();
        }

        exhaustVisitorReplies("A");
        assertThat(live.calls.get()).isEqualTo(Caps.VISITOR_CAP);
        assertThat(guard.complete(live, reply, "A", Caps.Kind.REPLY)).isEmpty();
    }
}
