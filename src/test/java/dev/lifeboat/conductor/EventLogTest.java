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
    void aSubscriberOnlyGetsEventsAppendedAfterItSubscribes() {
        EventLog log = new EventLog();
        log.append(AT, "replay.update", Map.of("id", "u01"));
        log.append(AT.plusSeconds(60), "replay.update", Map.of("id", "u02"));

        List<DomainEvent> seen = new ArrayList<>();
        log.subscribe(seen::add);
        log.append(AT.plusSeconds(120), "replay.update", Map.of("id", "u03"));

        assertThat(seen).extracting(DomainEvent::seq).containsExactly(3L);
        assertThat(seen).extracting(event -> event.data().get("id")).containsExactly("u03");
    }

    @Test
    void aSnapshotSubscriberGetsTheSnapshotFirstThenNewEventsInOrder() {
        EventLog log = new EventLog();
        log.append(AT, "replay.update", Map.of("id", "u01"));
        List<Object> seen = new ArrayList<>();
        log.subscribeWithSnapshot(
                () -> Map.of("lastLogged", "u01"),
                snapshot -> seen.add(snapshot),
                event -> seen.add(event));
        log.append(AT.plusSeconds(60), "replay.update", Map.of("id", "u02"));

        assertThat(seen).hasSize(2);
        assertThat(seen.get(0)).isEqualTo(Map.of("lastLogged", "u01"));
        assertThat(((DomainEvent) seen.get(1)).data().get("id")).isEqualTo("u02");
    }

    @Test
    void theStateUpdateRunsInsideTheLogLockBeforeTheEventIsDelivered() {
        EventLog log = new EventLog();
        StringBuilder state = new StringBuilder();
        List<String> order = new ArrayList<>();
        log.subscribe(event -> order.add("event:" + state));

        log.append(AT, "message.issued", Map.of("text", "hello"), () -> {
            state.append("updated");
            order.add("state");
        });

        assertThat(order).containsExactly("state", "event:updated");
    }

    @Test
    void resetStartsTheLogAgainAtSeqOneForExistingSubscribers() {
        EventLog log = new EventLog();
        log.append(AT, "replay.update", Map.of("id", "u01"));
        List<DomainEvent> seen = new ArrayList<>();
        log.subscribe(seen::add);

        log.reset();
        log.append(AT, "run.started", Map.of());

        assertThat(seen).extracting(DomainEvent::type).containsExactly("run.started");
        assertThat(seen.getFirst().seq()).isEqualTo(1);
    }
}
