package dev.lifeboat.web;

import static org.assertj.core.api.Assertions.assertThat;

import dev.lifeboat.conductor.Conductor;
import dev.lifeboat.conductor.DomainEvent;
import dev.lifeboat.conductor.EventLog;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.shutdown=immediate", "lifeboat.mode=recorded", "lifeboat.replay-speed=1000000"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ReplyEndpointTest {

    @LocalServerPort
    private int port;

    @Autowired
    private Conductor conductor;

    @Autowired
    private EventLog eventLog;

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private static HttpResponse<String> post(HttpClient client, URI uri, String body, String cookie)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .header("Content-Type", "application/json")
                .POST(body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));
        if (cookie != null) {
            builder.header("Cookie", cookie);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static List<DomainEvent> awaitEvents(List<DomainEvent> events, Predicate<DomainEvent> done)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            synchronized (events) {
                if (events.stream().anyMatch(done)) {
                    return List.copyOf(events);
                }
            }
            Thread.sleep(10);
        }
        synchronized (events) {
            return List.copyOf(events);
        }
    }

    private static List<DomainEvent> ofType(List<DomainEvent> events, String type) {
        return events.stream().filter(event -> event.type().equals(type)).toList();
    }

    @Test
    void blankReplyIsRefusedAndReplyBeforeTheDemoPassengerIsRefused() throws Exception {
        HttpClient client = HttpClient.newHttpClient();

        HttpResponse<String> blank = post(client, uri("/api/reply"), "{\"text\":\"   \"}", null);
        HttpResponse<String> missing = post(client, uri("/api/reply"), null, null);
        HttpResponse<String> early = post(client, uri("/api/reply"), "{\"text\":\"I can go tomorrow\"}", null);

        assertThat(blank.statusCode()).isEqualTo(400);
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(early.statusCode()).isEqualTo(409);
    }

    @Test
    void aReplyLongerThanTheBoxAllowsIsRefusedAndNothingIsLogged() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        List<DomainEvent> events = new ArrayList<>();
        eventLog.subscribe(event -> {
            synchronized (events) {
                events.add(event);
            }
        });
        HttpResponse<String> start = post(client, uri("/api/replay"), null, null);
        assertThat(start.statusCode()).isEqualTo(202);
        String cookie = start.headers().firstValue("Set-Cookie").orElse("").split(";")[0];
        awaitEvents(events, event -> event.type().equals("replay.finished"));
        assertThat(conductor.demo()).isPresent();
        int eventsBefore;
        synchronized (events) {
            eventsBefore = events.size();
        }

        String tooLong = "a".repeat(ReplayController.MAX_REPLY_LENGTH + 1);
        HttpResponse<String> refused = post(client, uri("/api/reply"),
                "{\"text\":\"" + tooLong + "\"}", cookie);

        assertThat(refused.statusCode()).isEqualTo(400);
        Thread.sleep(200);
        synchronized (events) {
            assertThat(events).hasSize(eventsBefore);
            assertThat(ofType(List.copyOf(events), "passenger.reply")).isEmpty();
        }

        String atLimit = "b".repeat(ReplayController.MAX_REPLY_LENGTH);
        HttpResponse<String> accepted = post(client, uri("/api/reply"),
                "{\"text\":\"" + atLimit + "\"}", cookie);
        assertThat(accepted.statusCode()).isEqualTo(202);
    }

    @Test
    void thePageSetsAVisitorCookieWhenMissingAndReusesItWhenPresent() throws Exception {
        HttpClient client = HttpClient.newHttpClient();

        HttpResponse<String> page = client.send(
                HttpRequest.newBuilder(uri("/")).GET().build(), HttpResponse.BodyHandlers.ofString());
        String setCookie = page.headers().firstValue("Set-Cookie").orElse("");

        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(setCookie).contains("lifeboat_visitor=");
        String cookie = setCookie.substring(0, setCookie.indexOf(';'));

        HttpResponse<String> again = client.send(
                HttpRequest.newBuilder(uri("/api/demo")).header("Cookie", cookie).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(again.headers().firstValue("Set-Cookie")).isEmpty();
    }

    @Test
    void presetRepliesChangeThePlanAndFlagAClaim() throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        List<DomainEvent> events = new ArrayList<>();
        eventLog.subscribe(event -> {
            synchronized (events) {
                events.add(event);
            }
        });

        HttpResponse<String> start = post(client, uri("/api/replay"), null, null);
        assertThat(start.statusCode()).isEqualTo(202);
        assertThat(start.headers().firstValue("Set-Cookie").orElse("")).contains("lifeboat_visitor=");
        String cookie = start.headers().firstValue("Set-Cookie").orElse("").split(";")[0];
        awaitEvents(events, event -> event.type().equals("replay.finished"));
        assertThat(conductor.demo()).isPresent();
        List<DomainEvent> beforeReplies = List.copyOf(events);

        int plansBeforeNeed = ofType(events, "plan.updated").size();
        int messagesBeforeNeed = ofType(events, "message.issued").size();
        HttpResponse<String> need = post(client, uri("/api/reply"),
                "{\"text\":\"I can't travel before 4pm\"}", cookie);
        assertThat(need.statusCode()).isEqualTo(202);
        List<DomainEvent> afterNeed = awaitEvents(events, event ->
                ofType(events, "caseworker.action").size() >= 1
                        && ofType(events, "plan.updated").size() > plansBeforeNeed);
        DomainEvent needAction = ofType(afterNeed, "caseworker.action").getFirst();
        assertThat(needAction.data().get("action")).isEqualTo("rebook_to_flight");
        assertThat(needAction.data().get("flagged")).isEqualTo(false);
        DomainEvent needPlan = ofType(afterNeed, "plan.updated").getLast();
        assertThat(needPlan.data().get("action")).isEqualTo("COME");
        assertThat(((java.util.Map<?, ?>) needPlan.data().get("seat")).get("id")).isEqualTo("NW-MAD-2");
        assertThat(ofType(afterNeed, "message.issued").size()).isGreaterThan(messagesBeforeNeed);

        int plansBeforeClaim = ofType(events, "plan.updated").size();
        HttpResponse<String> claim = post(client, uri("/api/reply"),
                "{\"text\":\"I'm travelling with my mother in a wheelchair\"}", cookie);
        assertThat(claim.statusCode()).isEqualTo(202);
        List<DomainEvent> afterClaim = awaitEvents(events, event ->
                event.type().equals("caseworker.action") && event.data().get("flagged").equals(true));
        DomainEvent claimAction = ofType(afterClaim, "caseworker.action").getLast();
        assertThat(claimAction.data().get("flagged")).isEqualTo(true);
        assertThat(claimAction.data().get("action")).isEqualTo("flag_for_help");
        assertThat(ofType(afterClaim, "plan.updated")).hasSize(plansBeforeClaim);

        int plansBeforeTomorrow = ofType(events, "plan.updated").size();
        HttpResponse<String> tomorrow = post(client, uri("/api/reply"),
                "{\"text\":\"I can go tomorrow\"}", cookie);
        assertThat(tomorrow.statusCode()).isEqualTo(202);
        List<DomainEvent> afterTomorrow = awaitEvents(events, event ->
                ofType(events, "plan.updated").size() > plansBeforeTomorrow
                        && ofType(events, "caseworker.action").stream()
                                .anyMatch(action -> action.data().get("action").equals("release_seat")));
        DomainEvent releasePlan = ofType(afterTomorrow, "plan.updated").getLast();
        assertThat(releasePlan.data().get("action")).isEqualTo("TRAVEL_LATER");
        assertThat(releasePlan.data().get("seat")).isNull();
        assertThat(ofType(afterTomorrow, "seat.released")).isNotEmpty();
        assertThat(ofType(afterTomorrow, "message.issued").getLast().data().get("text").toString())
                .contains("You chose to travel later; your seat is released and we will send a new plan");

        // A valid action with no held seat is refused by the Seat desk; plain code writes the sentence.
        int actionsBeforeLate = ofType(events, "caseworker.action").size();
        HttpResponse<String> late = post(client, uri("/api/reply"),
                "{\"text\":\"honestly any time after lunch is fine, no rush\"}", cookie);
        assertThat(late.statusCode()).isEqualTo(202);
        List<DomainEvent> afterLate = awaitEvents(events, event ->
                ofType(events, "caseworker.action").size() > actionsBeforeLate);
        DomainEvent lateAction = ofType(afterLate, "caseworker.action").getLast();
        assertThat(lateAction.data().get("action")).isEqualTo("rebook_to_flight");
        assertThat(lateAction.data().get("flagged")).isEqualTo(true);
        assertThat(lateAction.data().get("sentence"))
                .isEqualTo("I've flagged your message for the duty manager; your plan is unchanged.");
    }
}
