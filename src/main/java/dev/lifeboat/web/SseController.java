package dev.lifeboat.web;

import dev.lifeboat.Json;
import dev.lifeboat.conductor.EventLog;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
class SseController {

    private final EventLog log;

    SseController(EventLog log) {
        this.log = log;
    }

    /** Server-sent events fed by the append-only event log. */
    @GetMapping(value = "/api/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter events() {
        SseEmitter emitter = new SseEmitter(0L);
        AutoCloseable subscription = log.subscribe(event -> {
            try {
                emitter.send(SseEmitter.event().name("domain")
                        .data(Json.MAPPER.writeValueAsString(event)));
            } catch (Exception e) {
                emitter.completeWithError(e);
            }
        });
        Runnable close = () -> {
            try {
                subscription.close();
            } catch (Exception ignored) {
                // already closed
            }
        };
        emitter.onCompletion(close);
        emitter.onTimeout(close);
        emitter.onError(error -> close.run());
        return emitter;
    }
}
