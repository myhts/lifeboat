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

    private final List<DomainEvent> events = new ArrayList<>();
    private final List<Consumer<DomainEvent>> listeners = new CopyOnWriteArrayList<>();
    private long seq;

    public synchronized DomainEvent append(LocalDateTime at, String type, Map<String, Object> data) {
        DomainEvent event = new DomainEvent(++seq, at, type,
                Collections.unmodifiableMap(new LinkedHashMap<>(data)));
        events.add(event);
        for (Consumer<DomainEvent> listener : listeners) {
            listener.accept(event);
        }
        return event;
    }

    public synchronized List<DomainEvent> events() {
        return List.copyOf(events);
    }

    /** Follows new events; close the returned subscription when the stream ends. */
    public AutoCloseable subscribe(Consumer<DomainEvent> listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }
}
