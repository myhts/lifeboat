package dev.lifeboat.investigator;

import dev.lifeboat.replay.ReplayClock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs a model call with a wall-clock timeout while the scenario clock is paused. Any failure or timeout gives an
 * empty answer, and the caller falls back to plain rules.
 */
public final class Guard {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);

    private final ReplayClock clock;
    private final Duration timeout;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public Guard(ReplayClock clock) {
        this(clock, DEFAULT_TIMEOUT);
    }

    public Guard(ReplayClock clock, Duration timeout) {
        this.clock = clock;
        this.timeout = timeout;
    }

    public Optional<AssistantTurn> complete(ModelClient client, ModelRequest request) {
        clock.pause();
        Future<AssistantTurn> future = executor.submit(() -> client.complete(request));
        try {
            return Optional.ofNullable(future.get(timeout.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException | ExecutionException e) {
            future.cancel(true);
            return Optional.empty();
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return Optional.empty();
        } finally {
            clock.resume();
        }
    }
}
