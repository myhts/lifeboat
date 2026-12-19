package dev.lifeboat.conductor;

import java.time.LocalDateTime;
import java.util.Map;

/** One thing that happened, with scenario time, appended to the log by the Conductor. */
public record DomainEvent(long seq, LocalDateTime at, String type, Map<String, Object> data) {
}
