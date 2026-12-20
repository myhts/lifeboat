package dev.lifeboat.guard;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.Tool;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.replay.ReplayClock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;

class GuardTest {

    private final ReplayClock clock = new ReplayClock(LocalDateTime.of(2027, 3, 1, 9, 0));
    private final ModelRequest request = new ModelRequest("u01/step-1", List.of(), List.of());
    private final ModelRequest withTool = new ModelRequest("reply/1", List.of(),
            List.of(Tool.noArgs("keep_plan", "Keep the plan.")));

    @Test
    void aSlowModelTimesOutAndFallsBack() {
        Guard guard = new Guard(clock, Duration.ofMillis(50));
        ModelClient slow = req -> {
            LockSupport.parkNanos(Duration.ofSeconds(2).toNanos());
            return AssistantTurn.text("{}");
        };

        long started = System.nanoTime();
        Optional<ModelAnswer> answer = guard.complete(slow, request);
        Duration waited = Duration.ofNanos(System.nanoTime() - started);

        assertThat(answer).isEmpty();
        assertThat(waited).isLessThan(Duration.ofSeconds(1));
    }

    @Test
    void aFailingModelFallsBack() {
        Guard guard = new Guard(clock, Duration.ofSeconds(1));
        ModelClient failing = req -> {
            throw new IllegalStateException("model down");
        };

        assertThat(guard.complete(failing, request)).isEmpty();
    }

    @Test
    void theScenarioClockPausesWhileTheModelRuns() {
        Guard guard = new Guard(clock, Duration.ofSeconds(5));
        AtomicBoolean pausedInside = new AtomicBoolean();
        ModelClient model = req -> {
            pausedInside.set(clock.paused());
            assertThat(clock.advanceWall(Duration.ofSeconds(1), 320)).isEqualTo(Duration.ZERO);
            return AssistantTurn.text("ok");
        };

        Optional<ModelAnswer> answer = guard.complete(model, request);

        assertThat(answer).isPresent();
        assertThat(answer.get().model()).isEqualTo("unknown");
        assertThat(pausedInside).isTrue();
        assertThat(clock.paused()).isFalse();
    }

    @Test
    void aToolCallInTheRequestsToolListIsAccepted() {
        Guard guard = new Guard(clock, Duration.ofSeconds(1));
        ModelClient model = req -> new AssistantTurn("Keeping your plan.",
                List.of(new ToolCall("c1", "keep_plan", "{}")));

        Optional<ModelAnswer> answer = guard.complete(model, withTool);

        assertThat(answer).isPresent();
        assertThat(answer.get().turn().toolCalls()).extracting(ToolCall::name).containsExactly("keep_plan");
    }

    @Test
    void anUnknownToolOrActionIsRefused() {
        Guard guard = new Guard(clock, Duration.ofSeconds(1));
        ModelClient unknown = req -> new AssistantTurn("Done.",
                List.of(new ToolCall("c1", "upgrade_passenger", "{}")));

        assertThat(guard.complete(unknown, withTool)).isEmpty();
        assertThat(guard.complete(unknown, request)).isEmpty();
    }
}
