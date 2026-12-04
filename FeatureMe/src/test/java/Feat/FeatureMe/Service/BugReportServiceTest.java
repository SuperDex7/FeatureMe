package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;

import Feat.FeatureMe.Entity.BugReport;
import Feat.FeatureMe.Entity.User;

@DisplayName("Report a bug")
class BugReportServiceTest {

    private MongoTemplate mongo;
    private BugReportService service;
    private final Instant now = Instant.parse("2026-12-03T12:00:00Z");

    @BeforeEach
    void setUp() {
        mongo = mock(MongoTemplate.class);
        service = new BugReportService(mongo, "salt");
        when(mongo.insert(any(BugReport.class))).thenAnswer(call -> call.getArgument(0));
    }

    private static User jane() {
        User u = new User();
        u.setId("u1");
        u.setUserName("jane");
        return u;
    }

    private static BugReportService.Submission bug(String text) {
        return new BugReportService.Submission(text, "/post/123", "ios", "iPhone 15, iOS 26", "1.0.0", "me@example.com");
    }

    @Test
    @DisplayName("a report is saved with who sent it and where, open for the admin page")
    void saved() {
        BugReport r = service.submit(bug("  The play button does nothing on this post  "), jane(), "1.2.3.4", now);
        assertThat(r.getDescription()).isEqualTo("The play button does nothing on this post");
        assertThat(r.getReporterUserName()).isEqualTo("jane");
        assertThat(r.getPage()).isEqualTo("/post/123");
        assertThat(r.getPlatform()).isEqualTo("ios");
        assertThat(r.getStatus()).isEqualTo(BugReport.OPEN);
        // Logged in: we already know who they are, no extra email kept
        assertThat(r.getContactEmail()).isNull();
        // The IP address itself is never stored
        assertThat(r.getNetworkHash()).doesNotContain("1.2.3.4").isEqualTo(service.networkHash("1.2.3.4"));
    }

    @Test
    @DisplayName("too short is refused; very long is cut to 2000 characters")
    void length() {
        assertThatThrownBy(() -> service.submit(bug("broken"), jane(), "ip", now)).isInstanceOf(SaleException.class);
        assertThat(service.submit(bug("x".repeat(5000)), jane(), "ip", now).getDescription()).hasSize(2000);
    }

    @Test
    @DisplayName("logged out: allowed, with an optional real email to reply to")
    void loggedOut() {
        BugReport r = service.submit(bug("I can't log in, it spins forever"), null, "ip", now);
        assertThat(r.getReporterId()).isNull();
        assertThat(r.getContactEmail()).isEqualTo("me@example.com");
        BugReport junk = service.submit(new BugReportService.Submission("I can't log in, it spins forever", null, "web", null, null, "not an email"), null, "ip", now);
        assertThat(junk.getContactEmail()).isNull();
        assertThat(junk.getPlatform()).isEqualTo("web");
    }

    @Test
    @DisplayName("limits: 10 a day per account, 3 a day per network when logged out, 100 a day logged out in all")
    void limits() {
        when(mongo.count(argThat((Query q) -> q != null && q.getQueryObject().containsKey("reporterId")
            && "u1".equals(q.getQueryObject().get("reporterId"))), eq(BugReport.class))).thenReturn(10L);
        assertThatThrownBy(() -> service.submit(bug("Something is broken here"), jane(), "ip", now))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        when(mongo.count(argThat((Query q) -> q != null && q.getQueryObject().containsKey("networkHash")), eq(BugReport.class))).thenReturn(3L);
        assertThatThrownBy(() -> service.submit(bug("Something is broken here"), null, "ip", now))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        verify(mongo, never()).insert(any(BugReport.class));
    }

    @Test
    @DisplayName("the admin closes one as fixed or dismissed, once")
    void close() {
        User admin = jane();
        assertThatThrownBy(() -> service.close("b1", "MAYBE", "", admin, now)).isInstanceOf(SaleException.class);
        com.mongodb.client.result.UpdateResult done = com.mongodb.client.result.UpdateResult.acknowledged(1, 1L, null);
        when(mongo.updateFirst(any(Query.class), any(org.springframework.data.mongodb.core.query.Update.class), eq(BugReport.class))).thenReturn(done);
        service.close("b1", BugReport.FIXED, "Fixed in 1.0.1", admin, now);
        ArgumentCaptor<org.springframework.data.mongodb.core.query.Update> update = ArgumentCaptor.forClass(org.springframework.data.mongodb.core.query.Update.class);
        verify(mongo).updateFirst(any(Query.class), update.capture(), eq(BugReport.class));
        assertThat(update.getValue().getUpdateObject().get("$set").toString()).contains("FIXED").contains("Fixed in 1.0.1");
    }
}
