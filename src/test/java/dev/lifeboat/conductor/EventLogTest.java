package dev.lifeboat.conductor;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EventLogTest {

    private static final LocalDateTime AT = LocalDateTime.of(2027, 3, 1, 9, 0);

    @Test
    void aSubscriberFirstGetsTheEventsAlreadyInTheLogThenNewOnes() {
        EventLog log = new EventLog();
        log.append(AT, "replay.update", Map.of("id", "u01"));
        log.append(AT.plusSeconds(60), "replay.update", Map.of("id", "u02"));

        List<DomainEvent> seen = new ArrayList<>();
        log.subscribe(seen::add);
        log.append(AT.plusSeconds(120), "replay.update", Map.of("id", "u03"));

        assertThat(seen).extracting(DomainEvent::seq).containsExactly(1L, 2L, 3L);
        assertThat(seen).extracting(event -> event.data().get("id")).containsExactly("u01", "u02", "u03");
    }

    @Test
    void resetStartsTheLogAgainAtSeqOneForExistingSubscribers() {
        EventLog log = new EventLog();
        log.append(AT, "replay.update", Map.of("id", "u01"));
        List<DomainEvent> seen = new ArrayList<>();
        log.subscribe(seen::add);

        log.reset();
        log.append(AT, "run.started", Map.of());

        assertThat(seen).extracting(DomainEvent::type).containsExactly("replay.update", "run.started");
        assertThat(seen.get(1).seq()).isEqualTo(1);
    }
}
