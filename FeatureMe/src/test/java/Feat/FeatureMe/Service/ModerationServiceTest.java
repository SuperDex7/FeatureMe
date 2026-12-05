package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;

import com.mongodb.client.result.UpdateResult;

import Feat.FeatureMe.Entity.AdminAction;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.SaleListing;
import Feat.FeatureMe.Entity.User;

@DisplayName("Moderation")
class ModerationServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final SellingService selling = mock(SellingService.class);
    private final PostsService posts = mock(PostsService.class);
    private final S3Service s3 = mock(S3Service.class);
    private final ModerationGate gate = new ModerationGate(null);
    private final ModerationService service = new ModerationService(mongo, selling, posts, gate, new AdminAccess("boss-id"), s3);
    private final Instant now = Instant.parse("2026-12-02T12:00:00Z");

    private static User user(String id, String name, String role) {
        User u = new User();
        u.setId(id);
        u.setUserName(name);
        u.setEmail(name + "@example.com");
        u.setRole(role);
        return u;
    }

    private final User boss = user("boss-id", "boss", "USER");

    private static HttpStatus statusOf(Throwable e) {
        return ((SaleException) e).status();
    }

    private User stored(User u) {
        when(mongo.findById(u.getId(), User.class)).thenReturn(u);
        return u;
    }

    @Test
    @DisplayName("a timeout takes effect at once, is logged, and can be ended early")
    void timeout() {
        User fan = stored(user("fan-id", "fan", "USER"));
        service.timeOut("fan-id", "DAY", " spamming comments ", boss, now);

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(any(Query.class), update.capture(), eq(User.class));
        org.bson.Document set = (org.bson.Document) update.getValue().getUpdateObject().get("$set");
        assertThat(set.get("timedOutUntil")).isEqualTo(now.plus(Duration.ofDays(1)));
        assertThat(set.get("timeoutReason")).isEqualTo("spamming comments");
        assertThat(gate.restrictionFor("fan@example.com", now.plus(Duration.ofHours(23)))).isNotNull();
        assertThat(gate.restrictionFor("fan@example.com", now.plus(Duration.ofHours(25)))).isNull();
        ArgumentCaptor<AdminAction> logged = ArgumentCaptor.forClass(AdminAction.class);
        verify(mongo).insert(logged.capture());
        assertThat(logged.getValue().getAction()).isEqualTo("TIMEOUT");
        assertThat(logged.getValue().getByUserName()).isEqualTo("boss");

        fan.setTimedOutUntil(now.plus(Duration.ofDays(1)));
        service.endTimeout("fan-id", boss, now);
        assertThat(gate.restrictionFor("fan@example.com", now)).isNull();
    }

    @Test
    @DisplayName("only the listed lengths, and never yourself or another admin")
    void timeoutRules() {
        stored(user("fan-id", "fan", "USER"));
        stored(boss);
        stored(user("other-admin", "other", "USER"));
        ModerationService twoAdmins = new ModerationService(mongo, selling, posts, gate, new AdminAccess("boss-id,other-admin"), s3);

        assertThatThrownBy(() -> service.timeOut("fan-id", "YEAR", "", boss, now))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.timeOut("boss-id", "HOUR", "", boss, now)).hasMessageContaining("That's you");
        assertThatThrownBy(() -> twoAdmins.ban("other-admin", "", boss, now)).hasMessageContaining("Admins");
        verify(mongo, never()).insert(any(AdminAction.class));
    }

    @Test
    @DisplayName("a ban locks the account and takes their posts off sale; unbanning undoes both")
    void banAndUndo() {
        User fan = stored(user("fan-id", "fan", "USERPLUS"));
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(User.class)))
            .thenReturn(UpdateResult.acknowledged(1, 1L, null));
        when(selling.listedPostIds("fan-id")).thenReturn(List.of("p1", "p2"));
        when(selling.holdListing(eq("p1"), eq("BAN"))).thenReturn(true);
        when(selling.holdListing(eq("p2"), eq("BAN"))).thenReturn(false); // already held by hand

        assertThat(service.ban("fan-id", "stolen beats", boss, now)).isEqualTo(1);
        assertThat(gate.restrictionFor("fan@example.com", now.plus(Duration.ofDays(3650)))).isNotNull();

        fan.setRole("BANNED");
        fan.setRoleBeforeBan("USERPLUS");
        when(selling.releaseListing("p1", "BAN")).thenReturn(true);
        service.unban("fan-id", boss, now);
        assertThat(gate.restrictionFor("fan@example.com", now)).isNull();
        verify(selling).releaseListing("p1", "BAN");
        verify(selling).releaseListing("p2", "BAN");
    }

    @Test
    @DisplayName("unbanning gives Plus back only if it's still paid for or was given by hand")
    void roleAfterBan() {
        User u = user("u", "u", "BANNED");
        u.setRoleBeforeBan("USERPLUS");
        assertThat(ModerationService.roleAfterBan(u)).isEqualTo("USERPLUS"); // given by hand
        u.setSubscriptionStatus("active");
        assertThat(ModerationService.roleAfterBan(u)).isEqualTo("USERPLUS");
        u.setSubscriptionStatus("canceled");
        assertThat(ModerationService.roleAfterBan(u)).isEqualTo("USER");
        u.setAppleSubscriptionStatus("active");
        assertThat(ModerationService.roleAfterBan(u)).isEqualTo("USERPLUS");
        u.setRoleBeforeBan(null);
        assertThat(ModerationService.roleAfterBan(u)).isEqualTo("USER");
    }

    private Posts post(String heldBy) {
        Posts p = new Posts();
        p.setId("6b10a3df9811be8210edb634");
        p.setTitle("TESTER");
        p.setAuthor(user("fan-id", "fan", "USER"));
        SaleListing sale = new SaleListing();
        sale.setMp3Key("private/x.mp3");
        sale.setHeldBy(heldBy);
        p.setSale(sale);
        when(mongo.findById("6b10a3df9811be8210edb634", Posts.class)).thenReturn(p);
        return p;
    }

    @Test
    @DisplayName("posts are found from a link, and a ban's hold can't be undone by hand")
    void posts() {
        post("BAN");
        assertThat(service.post("https://featureme.co/post/6B10A3DF9811BE8210EDB634?x=1").title()).isEqualTo("TESTER");
        assertThatThrownBy(() -> service.post("nope")).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.releasePost("6b10a3df9811be8210edb634", boss, now)).hasMessageContaining("Unban");

        post(null);
        when(selling.holdListing("6b10a3df9811be8210edb634", "ADMIN")).thenReturn(true);
        service.holdPost("6b10a3df9811be8210edb634", "copyright claim", boss, now);
        service.deletePost("6b10a3df9811be8210edb634", "", boss, now);
        verify(posts).deletePost("6b10a3df9811be8210edb634");
    }

    @Test
    @DisplayName("removing a picture clears it, deletes the file and is logged")
    void removeImage() {
        User fan = stored(user("fan-id", "fan", "USER"));
        fan.setProfilePic("https://bucket.s3.amazonaws.com/pp/fan.png");
        when(s3.extractKeyFromUrl("https://bucket.s3.amazonaws.com/pp/fan.png")).thenReturn("pp/fan.png");

        service.removeImage("fan-id", "profilePic", "vulgar", boss, now);

        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(any(Query.class), update.capture(), eq(User.class));
        assertThat(((org.bson.Document) update.getValue().getUpdateObject().get("$set")).get("profilePic")).isEqualTo("");
        verify(s3).deleteFile("pp/fan.png");
        ArgumentCaptor<AdminAction> logged = ArgumentCaptor.forClass(AdminAction.class);
        verify(mongo).insert(logged.capture());
        assertThat(logged.getValue().getAction()).isEqualTo("REMOVE_PICTURE");

        assertThatThrownBy(() -> service.removeImage("fan-id", "banner", "", boss, now)).hasMessageContaining("nothing");
        assertThatThrownBy(() -> service.removeImage("fan-id", "bio", "", boss, now))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("deleting any comment as admin is logged with what it said")
    void deleteComment() {
        Feat.FeatureMe.Entity.PostComment c = new Feat.FeatureMe.Entity.PostComment();
        c.setId("c1");
        c.setPostId("p1");
        c.setUserName("troll");
        c.setComment("nasty");
        when(posts.deleteCommentAsAdmin("c1")).thenReturn(c);
        service.deleteComment("c1", "harassment", boss, now);
        ArgumentCaptor<AdminAction> logged = ArgumentCaptor.forClass(AdminAction.class);
        verify(mongo).insert(logged.capture());
        assertThat(logged.getValue().getDetail()).contains("nasty");

        when(posts.deleteCommentAsAdmin("gone")).thenReturn(null);
        assertThatThrownBy(() -> service.deleteComment("gone", "", boss, now))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
