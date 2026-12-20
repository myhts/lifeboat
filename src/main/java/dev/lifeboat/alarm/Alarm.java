package dev.lifeboat.alarm;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.time.Duration;

/**
 * A circuit breaker on the fake booking system. When it opens, its state-change event wakes the Investigator;
 * the breaker does nothing else (scope row 2).
 */
public final class Alarm {

    private final BookingSystem bookingSystem;
    private final CircuitBreaker breaker;

    public Alarm(BookingSystem bookingSystem, Runnable onOpen) {
        this.bookingSystem = bookingSystem;
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(2)
                .minimumNumberOfCalls(2)
                .failureRateThreshold(50f)
                .waitDurationInOpenState(Duration.ofSeconds(120))
                .build();
        this.breaker = CircuitBreaker.of("booking-system", config);
        breaker.getEventPublisher().onStateTransition(event -> {
            if (event.getStateTransition().getToState() == CircuitBreaker.State.OPEN) {
                onOpen.run();
            }
        });
    }

    /** Makes one call through the breaker; failures are recorded, not thrown. */
    public void check() {
        try {
            breaker.executeRunnable(bookingSystem::check);
        } catch (RuntimeException ignored) {
            // the breaker has recorded the failure
        }
    }

    public String state() {
        return breaker.getState().name();
    }

    /** Closes the breaker again for a fresh run. */
    public void reset() {
        breaker.reset();
    }
}
