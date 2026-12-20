package dev.lifeboat.conductor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The append-only record of what happened; screens read it, SSE follows it. */
public final class EventLog {

    private final Object lock = new Object();
    private final List<DomainEvent> events = new ArrayList<>();
    private final List<Consumer<DomainEvent>> listeners = new CopyOnWriteArrayList<>();
    private long seq;

    /** Appends an event and hands it to every listener, in order. Listeners must be quick and not throw. */
    public DomainEvent append(LocalDateTime at, String type, Map<String, Object> data) {
        return append(at, type, data, () -> {
        });
    }

    /**
     * Appends an event, running {@code stateUpdate} inside the log's lock before the event is created and handed
     * to listeners. A snapshot built under the same lock sees the state and the event together or neither.
     */
    public DomainEvent append(LocalDateTime at, String type, Map<String, Object> data, Runnable stateUpdate) {
        synchronized (lock) {
            stateUpdate.run();
            DomainEvent event = new DomainEvent(++seq, at, type,
                    Collections.unmodifiableMap(new LinkedHashMap<>(data)));
            events.add(event);
            for (Consumer<DomainEvent> listener : listeners) {
                listener.accept(event);
            }
            return event;
        }
    }

    /**
     * Follows the log from now on: each new event, in order. Earlier events are not replayed. Close the returned
     * subscription when the stream ends.
     */
    public AutoCloseable subscribe(Consumer<DomainEvent> listener) {
        synchronized (lock) {
            listeners.add(listener);
            return () -> listeners.remove(listener);
        }
    }

    /**
     * Hands the connection one snapshot first, then each new event, in order. The snapshot is built under the
     * log's lock, so anything appended before it is in the snapshot and anything after arrives as an event.
     */
    public AutoCloseable subscribeWithSnapshot(Supplier<Map<String, Object>> snapshot,
                                               Consumer<Map<String, Object>> onSnapshot,
                                               Consumer<DomainEvent> listener) {
        synchronized (lock) {
            onSnapshot.accept(snapshot.get());
            listeners.add(listener);
            return () -> listeners.remove(listener);
        }
    }

    /** Empties the log for a fresh run; existing subscribers stay subscribed and get what comes next. */
    public void reset() {
        synchronized (lock) {
            events.clear();
            seq = 0;
        }
    }

    /** How many listeners are following the log; tests wait on this before sending events. */
    public int subscriberCount() {
        return listeners.size();
    }
}
