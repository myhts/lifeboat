package dev.lifeboat.web;

import dev.lifeboat.Json;
import dev.lifeboat.conductor.Conductor;
import dev.lifeboat.conductor.DomainEvent;
import dev.lifeboat.conductor.EventLog;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
class SseController {

    /** How many events one connection may fall behind before the stream is closed. */
    static final int QUEUE_CAPACITY = 256;

    private static final Logger LOG = LoggerFactory.getLogger(SseController.class);

    private final EventLog log;
    private final Conductor conductor;

    SseController(EventLog log, Conductor conductor) {
        this.log = log;
        this.conductor = conductor;
    }

    /** Server-sent events: one snapshot on connect, then the append-only event log. */
    @GetMapping(value = "/api/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter events() {
        return new Connection().start();
    }

    private record Frame(String name, String json) {
    }

    /** One client's stream: events are queued on the appending thread and sent from this connection's own thread. */
    private final class Connection {

        private final SseEmitter emitter = new SseEmitter(0L);
        private final BlockingQueue<Frame> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
        private final AtomicBoolean closed = new AtomicBoolean();
        private volatile AutoCloseable subscription;
        private volatile Thread sender;

        SseEmitter start() {
            emitter.onCompletion(this::close);
            emitter.onTimeout(this::close);
            emitter.onError(error -> close());
            subscription = log.subscribeWithSnapshot(conductor::snapshot, this::offerSnapshot, this::offer);
            sender = Thread.ofVirtual().name("sse-sender").start(this::drain);
            return emitter;
        }

        private void offerSnapshot(Map<String, Object> snapshot) {
            // The queue is empty and this is the only catch-up item, so the 256-event queue can never be filled
            // by a page that connects late (ADR: snapshot on connect).
            queue.offer(new Frame("snapshot", Json.MAPPER.writeValueAsString(snapshot)));
        }

        private void offer(DomainEvent event) {
            if (closed.get()) {
                return;
            }
            if (!queue.offer(new Frame("domain", Json.MAPPER.writeValueAsString(event)))) {
                fail(new IllegalStateException("SSE client fell behind; closing stream"));
            }
        }

        private void drain() {
            try {
                while (!closed.get()) {
                    Frame frame = queue.take();
                    if (closed.get()) {
                        return;
                    }
                    emitter.send(SseEmitter.event().name(frame.name()).data(frame.json()));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                fail(e);
            }
        }

        private void fail(Exception error) {
            if (closed.compareAndSet(false, true)) {
                LOG.warn("Closing SSE stream: {}", error.getMessage());
                try {
                    emitter.completeWithError(error);
                } catch (RuntimeException ignored) {
                    // the container already closed it
                }
                cleanup();
            }
        }

        private void close() {
            if (closed.compareAndSet(false, true)) {
                cleanup();
            }
        }

        private void cleanup() {
            AutoCloseable current = subscription;
            if (current != null) {
                try {
                    current.close();
                } catch (Exception ignored) {
                    // already closed
                }
            }
            Thread thread = sender;
            if (thread != null && thread != Thread.currentThread()) {
                thread.interrupt();
            }
        }
    }
}
