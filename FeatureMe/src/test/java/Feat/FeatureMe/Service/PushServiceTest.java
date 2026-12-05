package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.core.query.UpdateDefinition;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@DisplayName("Phone push notifications")
class PushServiceTest {

    private static final String TOKEN_A = "ExponentPushToken[aaaaaaaaaaaaaaaaaaaaaa]";
    private static final String TOKEN_B = "ExponentPushToken[bbbbbbbbbbbbbbbbbbbbbb]";

    private MongoTemplate mongo;
    private HttpClient http;
    private PushService push;

    @BeforeEach
    void setUp() {
        mongo = mock(MongoTemplate.class);
        http = mock(HttpClient.class);
        push = new PushService(mongo, true, "", http);
    }

    /** What was sent to Expo, as JSON */
    private JsonNode sent() throws Exception {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        return new ObjectMapper().readTree(body(request.getValue()));
    }

    private static String body(HttpRequest request) throws Exception {
        List<ByteBuffer> parts = new ArrayList<>();
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<>() {
            public void onSubscribe(Flow.Subscription s) { s.request(Long.MAX_VALUE); }
            public void onNext(ByteBuffer item) { parts.add(item); }
            public void onError(Throwable t) { done.countDown(); }
            public void onComplete() { done.countDown(); }
        });
        done.await();
        StringBuilder out = new StringBuilder();
        for (ByteBuffer b : parts) out.append(StandardCharsets.UTF_8.decode(b));
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private void expoAnswers(String json) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(json);
        doReturn(response).when(http).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test
    @DisplayName("only real Expo push tokens are stored")
    void tokens() {
        assertThat(PushService.isValidToken(TOKEN_A)).isTrue();
        assertThat(PushService.isValidToken("ExpoPushToken[xxxxxxxxxxxxxxxx]")).isTrue();
        assertThat(PushService.isValidToken("not-a-token")).isFalse();
        assertThat(PushService.isValidToken("ExponentPushToken[]")).isFalse();
        assertThatThrownBy(() -> push.register("alice", "nope", "ios", Instant.now())).isInstanceOf(SaleException.class);

        push.register("alice", TOKEN_A, "ios", Instant.now());
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).upsert(any(Query.class), update.capture(), eq(PushService.TOKENS));
        assertThat(update.getValue().getUpdateObject().get("$set", Document.class))
            .containsEntry("userName", "alice").containsEntry("platform", "ios");
    }

    @Test
    @DisplayName("everything is on until switched off; unknown settings are ignored")
    void settings() {
        assertThat(push.settings("alice")).containsEntry("messages", true).containsEntry("likes", true).hasSize(7);
        when(mongo.findById("alice", Document.class, PushService.SETTINGS)).thenReturn(new Document("likes", false));
        assertThat(push.settings("alice")).containsEntry("likes", false).containsEntry("comments", true);

        push.updateSettings("alice", Map.of("likes", false, "nonsense", false));
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).upsert(any(Query.class), update.capture(), eq(PushService.SETTINGS));
        assertThat(update.getValue().getUpdateObject().get("$set", Document.class)).containsOnlyKeys("likes");
    }

    @Test
    @DisplayName("a push goes to each of their phones with the screen to open")
    void delivers() throws Exception {
        when(mongo.find(any(Query.class), eq(Document.class), eq(PushService.TOKENS)))
            .thenReturn(List.of(new Document("_id", TOKEN_A), new Document("_id", TOKEN_B)));
        expoAnswers("{\"data\":[{\"status\":\"ok\"},{\"status\":\"ok\"}]}");

        push.deliver(List.of("alice"), PushService.Kind.LIKES, "bob", "p1", "bob", "Liked Your Post!", "/post/p1", null);

        JsonNode messages = sent();
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).path("to").asText()).isEqualTo(TOKEN_A);
        assertThat(messages.get(0).path("title").asText()).isEqualTo("bob");
        assertThat(messages.get(0).path("body").asText()).isEqualTo("Liked Your Post!");
        assertThat(messages.get(0).path("data").path("url").asText()).isEqualTo("/post/p1");
        verify(mongo, never()).remove(any(Query.class), eq(PushService.TOKENS));
    }

    @Test
    @DisplayName("nothing is sent to someone who switched that kind off")
    void respectsSettings() throws Exception {
        when(mongo.find(any(Query.class), eq(Document.class), eq(PushService.SETTINGS)))
            .thenReturn(List.of(new Document("_id", "alice")));
        push.deliver(List.of("alice"), PushService.Kind.LIKES, "bob", "p1", "bob", "Liked Your Post!", "/post/p1", null);
        verify(http, never()).send(any(), any());
    }

    @Test
    @DisplayName("a phone Expo says is gone stops being sent to")
    void removesDeadTokens() {
        push.removeDeadTokens(List.of(TOKEN_A, TOKEN_B),
            "{\"data\":[{\"status\":\"ok\"},{\"status\":\"error\",\"details\":{\"error\":\"DeviceNotRegistered\"}}]}");
        ArgumentCaptor<Query> removed = ArgumentCaptor.forClass(Query.class);
        verify(mongo).remove(removed.capture(), eq(PushService.TOKENS));
        assertThat(removed.getValue().getQueryObject().toJson()).contains(TOKEN_B).doesNotContain(TOKEN_A);
    }

    @Test
    @DisplayName("switched off entirely (tests, local setups): nothing is queued")
    void disabled() throws Exception {
        PushService off = new PushService(mongo, false, "", http);
        off.send("alice", PushService.Kind.LIKES, "bob", "p1", "bob", "Liked Your Post!", "/post/p1");
        off.sendChatMessage("c1", "crew", List.of("alice", "bob"), "bob", "hi");
        Thread.sleep(100);
        verify(mongo, never()).find(any(Query.class), eq(Document.class), any(String.class));
    }

    @Test
    @DisplayName("chat files are described, long text is shortened")
    void previews() {
        assertThat(PushService.chatPreview("IMG_2041.JPG", true)).isEqualTo("Sent a photo");
        assertThat(PushService.chatPreview("beat.wav", true)).isEqualTo("Sent an audio file");
        assertThat(PushService.chatPreview("notes.pdf", true)).isEqualTo("Sent a file");
        assertThat(PushService.chatPreview("yo", false)).isEqualTo("yo");
        assertThat(PushService.shorten("a".repeat(500))).hasSize(180).endsWith("…");
        assertThat(PushService.shorten("two\n\nlines")).isEqualTo("two lines");
    }

    /** push_limits as an in-memory count, like MongoDB's $inc upsert */
    private void countForReal() {
        Map<Object, Integer> counts = new HashMap<>();
        doAnswer(call -> {
            Object id = call.getArgument(0, Query.class).getQueryObject().get("_id");
            int n = counts.merge(id, 1, Integer::sum);
            return new Document("_id", id).append("n", n);
        }).when(mongo).findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
            eq(Document.class), eq(PushService.LIMITS));
    }

    @Test
    @DisplayName("like, unlike, like again: one push a day; a new day pushes again")
    void repeatLikes() {
        countForReal();
        Instant now = Instant.parse("2026-12-03T12:00:00Z");
        List<String> alice = List.of("alice");
        assertThat(push.notTooMany(alice, PushService.Kind.LIKES, "bob", "p1", now)).containsExactly("alice");
        assertThat(push.notTooMany(alice, PushService.Kind.LIKES, "bob", "p1", now.plusSeconds(5))).isEmpty();
        assertThat(push.notTooMany(alice, PushService.Kind.FOLLOWS, "bob", null, now)).containsExactly("alice");
        assertThat(push.notTooMany(alice, PushService.Kind.FOLLOWS, "bob", null, now.plusSeconds(5))).isEmpty();
        // A different post, or someone else, still goes through
        assertThat(push.notTooMany(alice, PushService.Kind.LIKES, "bob", "p2", now)).containsExactly("alice");
        assertThat(push.notTooMany(alice, PushService.Kind.LIKES, "carol", "p1", now)).containsExactly("alice");
        assertThat(push.notTooMany(alice, PushService.Kind.LIKES, "bob", "p1", now.plus(Duration.ofDays(1)))).containsExactly("alice");
    }

    @Test
    @DisplayName("one person can't flood someone: 20 an hour from them, and comments on one post every 10 minutes")
    void fromOnePerson() {
        countForReal();
        Instant now = Instant.parse("2026-12-03T12:00:00Z");
        List<String> alice = List.of("alice");
        int pushed = 0;
        for (int i = 0; i < 30; i++) {
            pushed += push.notTooMany(alice, PushService.Kind.LIKES, "bob", "p" + i, now).size();
        }
        assertThat(pushed).isEqualTo(PushService.FROM_ONE_PERSON_PER_HOUR);
        assertThat(push.notTooMany(alice, PushService.Kind.LIKES, "carol", "p1", now)).containsExactly("alice");

        assertThat(push.notTooMany(alice, PushService.Kind.COMMENTS, "dan", "p1", now)).containsExactly("alice");
        assertThat(push.notTooMany(alice, PushService.Kind.COMMENTS, "dan", "p1", now.plusSeconds(60))).isEmpty();
        assertThat(push.notTooMany(alice, PushService.Kind.COMMENTS, "dan", "p1", now.plus(Duration.ofMinutes(10)))).containsExactly("alice");
    }

    @Test
    @DisplayName("a busy chat is quiet after 10 pushes a minute; sales always go through")
    void chatsAndSales() {
        countForReal();
        Instant now = Instant.parse("2026-12-03T12:00:00Z");
        List<String> alice = List.of("alice");
        int pushed = 0;
        for (int i = 0; i < 25; i++) pushed += push.notTooMany(alice, PushService.Kind.MESSAGES, "bob", "c1", now).size();
        assertThat(pushed).isEqualTo(PushService.CHAT_PER_MINUTE);
        assertThat(push.notTooMany(alice, PushService.Kind.MESSAGES, "bob", "c2", now)).containsExactly("alice");
        assertThat(push.notTooMany(alice, PushService.Kind.MESSAGES, "bob", "c1", now.plusSeconds(60))).containsExactly("alice");

        for (int i = 0; i < 100; i++) {
            assertThat(push.notTooMany(alice, PushService.Kind.SALES, "bob", "p1", now)).containsExactly("alice");
        }
    }

    @Test
    @DisplayName("if the counts can't be read, the push still goes out")
    void failsOpen() {
        when(mongo.findAndModify(any(Query.class), any(UpdateDefinition.class), any(FindAndModifyOptions.class),
            eq(Document.class), eq(PushService.LIMITS))).thenThrow(new RuntimeException("down"));
        assertThat(push.notTooMany(List.of("alice"), PushService.Kind.LIKES, "bob", "p1", Instant.now())).containsExactly("alice");
    }
}
