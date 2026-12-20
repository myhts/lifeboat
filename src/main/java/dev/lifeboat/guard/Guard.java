package dev.lifeboat.guard;

import dev.lifeboat.model.AssistantTurn;
import dev.lifeboat.model.ModelClient;
import dev.lifeboat.model.ModelRequest;
import dev.lifeboat.model.ToolCall;
import dev.lifeboat.replay.ReplayClock;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Runs a model call with a wall-clock timeout while the scenario clock is paused. Any failure, timeout or a tool
 * call not in the request's tool list gives an empty answer, and the caller falls back to plain rules. For live
 * calls it also applies the caps: replies stop at the visitor cap (plain rules carry on), and each kind stops at
 * its daily cap (100 replay calls, 200 reply calls), using recorded answers when one is saved for the call,
 * otherwise plain rules.
 */
public final class Guard {

    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(10);

    private static final Logger LOG = LoggerFactory.getLogger(Guard.class);

    private final ReplayClock clock;
    private final Duration timeout;
    private final Caps caps;
    private final ModelClient recorded;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public Guard(ReplayClock clock) {
        this(clock, DEFAULT_TIMEOUT, new Caps(), null);
    }

    public Guard(ReplayClock clock, Duration timeout) {
        this(clock, timeout, new Caps(), null);
    }

    public Guard(ReplayClock clock, Duration timeout, Caps caps, ModelClient recorded) {
        this.clock = clock;
        this.timeout = timeout;
        this.caps = caps == null ? new Caps() : caps;
        this.recorded = recorded;
    }

    public Optional<ModelAnswer> complete(ModelClient client, ModelRequest request) {
        return complete(client, request, null, Caps.Kind.REPLAY);
    }

    public Optional<ModelAnswer> complete(ModelClient client, ModelRequest request, String visitorId) {
        return complete(client, request, visitorId, Caps.Kind.REPLAY);
    }

    public Optional<ModelAnswer> complete(ModelClient client, ModelRequest request, String visitorId,
                                          Caps.Kind kind) {
        ModelClient chosen = client;
        if (client.live()) {
            Caps.Route route = caps.route(visitorId, kind);
            if (route == Caps.Route.RULES) {
                LOG.info("Model call {} over the visitor cap; plain rules carry on", request.label());
                return Optional.empty();
            }
            if (route == Caps.Route.RECORDED) {
                if (recorded == null) {
                    return Optional.empty();
                }
                chosen = recorded;
            }
        }
        Optional<AssistantTurn> answer = call(chosen, request);
        if (answer.isEmpty()) {
            return Optional.empty();
        }
        for (ToolCall call : answer.get().toolCalls()) {
            if (!request.toolNames().contains(call.name())) {
                LOG.warn("Model call {} asked for tool {} which is not in its tool list",
                        request.label(), call.name());
                return Optional.empty();
            }
        }
        return Optional.of(new ModelAnswer(answer.get(), chosen.modelName()));
    }

    private Optional<AssistantTurn> call(ModelClient client, ModelRequest request) {
        clock.pause();
        Future<AssistantTurn> future = executor.submit(() -> client.complete(request));
        try {
            return Optional.ofNullable(future.get(timeout.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException e) {
            future.cancel(true);
            LOG.warn("Model call {} timed out after {}", request.label(), timeout, e);
            return Optional.empty();
        } catch (ExecutionException e) {
            future.cancel(true);
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            LOG.warn("Model call {} failed", request.label(), cause);
            return Optional.empty();
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            LOG.warn("Model call {} was interrupted", request.label(), e);
            return Optional.empty();
        } finally {
            clock.resume();
        }
    }
}
