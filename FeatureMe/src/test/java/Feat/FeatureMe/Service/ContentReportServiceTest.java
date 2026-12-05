package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;

import Feat.FeatureMe.Entity.ChatMessage;
import Feat.FeatureMe.Entity.ContentReport;
import Feat.FeatureMe.Entity.PostComment;
import Feat.FeatureMe.Entity.User;

@DisplayName("Reporting posts, comments, profiles and messages")
class ContentReportServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final ChatService chats = mock(ChatService.class);
    private final ContentReportService service = new ContentReportService(mongo, chats);
    private final Instant now = Instant.parse("2026-12-02T12:00:00Z");

    private static User user(String id, String name) {
        User u = new User();
        u.setId(id);
        u.setUserName(name);
        return u;
    }

    private final User reporter = user("r1", "reporter");

    private static HttpStatus statusOf(Throwable e) {
        return ((SaleException) e).status();
    }

    private ContentReport saved() {
        ArgumentCaptor<ContentReport> saved = ArgumentCaptor.forClass(ContentReport.class);
        verify(mongo).insert(saved.capture());
        return saved.getValue();
    }

    @Test
    @DisplayName("each kind has its own reasons")
    void reasons() {
        assertThatThrownBy(() -> service.report("COMMENT", "c1", "STOLEN_MUSIC", "", reporter, now))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.report("CHAT", "c1", "SPAM", "", reporter, now))
            .hasMessageContaining("can't report");
        verify(mongo, never()).insert(any(ContentReport.class));
    }

    @Test
    @DisplayName("a comment report keeps a copy of the comment and whose it is")
    void comment() {
        PostComment c = new PostComment();
        c.setId("c1");
        c.setPostId("p1");
        c.setUserName("troll");
        c.setComment("something nasty");
        when(mongo.findById("c1", PostComment.class)).thenReturn(c);
        when(mongo.findOne(any(Query.class), eq(User.class))).thenReturn(user("t1", "troll"));

        service.report("COMMENT", "c1", "HARASSMENT", "  keeps doing this ", reporter, now);

        ContentReport r = saved();
        assertThat(r.getText()).isEqualTo("something nasty");
        assertThat(r.getOwnerUserName()).isEqualTo("troll");
        assertThat(r.getOwnerId()).isEqualTo("t1");
        assertThat(r.getPostId()).isEqualTo("p1");
        assertThat(r.getDetails()).isEqualTo("keeps doing this");
        assertThat(r.getStatus()).isEqualTo("OPEN");
    }

    @Test
    @DisplayName("you can't report your own things, or the same thing twice")
    void ownAndTwice() {
        PostComment mine = new PostComment();
        mine.setId("c2");
        mine.setUserName("reporter");
        when(mongo.findById("c2", PostComment.class)).thenReturn(mine);
        assertThatThrownBy(() -> service.report("COMMENT", "c2", "SPAM", "", reporter, now)).hasMessageContaining("yours");

        when(mongo.findOne(any(Query.class), eq(User.class))).thenReturn(user("x1", "someone"));
        when(mongo.insert(any(ContentReport.class))).thenThrow(new DuplicateKeyException("dup"));
        assertThatThrownBy(() -> service.report("PROFILE", "someone", "SPAM", "", reporter, now))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    @DisplayName("at most 20 reports a day from one account")
    void dailyLimit() {
        when(mongo.count(any(Query.class), eq(ContentReport.class))).thenReturn(20L);
        assertThatThrownBy(() -> service.report("PROFILE", "someone", "SPAM", "", reporter, now))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
    }

    private ChatMessage message(String id, String sender, String text, Instant time) {
        ChatMessage m = new ChatMessage(id, text, sender, "room", time, ChatMessage.MessageType.CHAT);
        return m;
    }

    @Test
    @DisplayName("only people in the chat can report a message, which is kept with the 5 before it")
    void messages() {
        ChatMessage bad = message("m9", "troll", "threat", now);
        when(mongo.findById("m9", ChatMessage.class)).thenReturn(bad);
        when(chats.isUserInChat("room", "reporter")).thenReturn(false);
        assertThatThrownBy(() -> service.report("MESSAGE", "m9", "THREATS", "", reporter, now))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));

        when(chats.isUserInChat("room", "reporter")).thenReturn(true);
        List<ChatMessage> before = new ArrayList<>();
        for (int i = 1; i <= 5; i++) before.add(message("m" + (9 - i), i % 2 == 0 ? "reporter" : "troll", "msg " + i, now.minusSeconds(i)));
        when(mongo.find(any(Query.class), eq(ChatMessage.class))).thenReturn(before);

        service.report("MESSAGE", "m9", "THREATS", "", reporter, now);

        ContentReport r = saved();
        assertThat(r.getContext()).hasSize(6);
        assertThat(r.getContext().get(0).text()).isEqualTo("msg 5"); // oldest first
        assertThat(r.getContext().get(5).id()).isEqualTo("m9");
        assertThat(r.getOwnerUserName()).isEqualTo("troll");
    }

    @Test
    @DisplayName("actions taken (delete, time out...) are added to an open report, which stays open")
    void recordAction() {
        User admin = user("a1", "boss");
        when(mongo.updateFirst(any(Query.class), any(org.springframework.data.mongodb.core.query.Update.class), eq(ContentReport.class)))
            .thenReturn(com.mongodb.client.result.UpdateResult.acknowledged(1, 1L, null));
        ContentReport.TakenAction a = service.recordAction("rep1", "comment", "Deleted the comment", admin, now);
        assertThat(a.did()).isEqualTo("Deleted the comment");
        assertThat(a.by()).isEqualTo("boss");
        ArgumentCaptor<org.springframework.data.mongodb.core.query.Update> update =
            ArgumentCaptor.forClass(org.springframework.data.mongodb.core.query.Update.class);
        verify(mongo).updateFirst(any(Query.class), update.capture(), eq(ContentReport.class));
        assertThat(update.getValue().getUpdateObject().toString()).contains("$push").doesNotContain("status");

        assertThatThrownBy(() -> service.recordAction("rep1", "nuke", "x", admin, now)).isInstanceOf(SaleException.class);

        // Already closed
        when(mongo.updateFirst(any(Query.class), any(org.springframework.data.mongodb.core.query.Update.class), eq(ContentReport.class)))
            .thenReturn(com.mongodb.client.result.UpdateResult.acknowledged(0, 0L, null));
        when(mongo.exists(any(Query.class), eq(ContentReport.class))).thenReturn(true);
        assertThatThrownBy(() -> service.recordAction("rep1", "timeout", "Timed out @troll", admin, now))
            .extracting(e -> statusOf(e)).isEqualTo(HttpStatus.CONFLICT);
    }
}
