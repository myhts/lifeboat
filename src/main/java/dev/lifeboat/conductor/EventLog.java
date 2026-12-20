package dev.lifeboat.conductor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** The append-only record of what happened; screens read it, SSE follows it. */
public final class EventLog {

    private final Object lock = new Object();
    private final List<DomainEvent> events = new ArrayList<>();
    private final List<Consumer<DomainEvent>> listeners = new CopyOnWriteArrayList<>();
    private long seq;

    public DomainEvent append(LocalDateTime at, String type, Map<String, Object> data) {
        DomainEvent event;
        List<Consumer<DomainEvent>> snapshot;
        synchronized (lock) {
            event = new DomainEvent(++seq, at, type,
                    Collections.unmodifiableMap(new LinkedHashMap<>(data)));
            events.add(event);
            snapshot = List.copyOf(listeners);
        }
        for (Consumer<DomainEvent> listener : snapshot) {
            listener.accept(event);
        }
        return event;
    }

    /** Follows new events; close the returned subscription when the stream ends. */
    public AutoCloseable subscribe(Consumer<DomainEvent> listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    /** How many listeners are following the log; tests wait on this before sending events. */
    public int subscriberCount() {
        return listeners.size();
    }
}
