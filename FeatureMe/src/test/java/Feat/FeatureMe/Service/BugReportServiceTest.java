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
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;

import Feat.FeatureMe.Entity.BugReport;
import Feat.FeatureMe.Entity.User;

@DisplayName("Report a bug")
class BugReportServiceTest {

    private MongoTemplate mongo;
    private S3Service s3;
    private BugReportService service;
    private final Instant now = Instant.parse("2026-12-03T12:00:00Z");

    @BeforeEach
    void setUp() {
        mongo = mock(MongoTemplate.class);
        s3 = mock(S3Service.class);
        service = new BugReportService(mongo, s3, "salt");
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
    @DisplayName("the admin closes one as fixed or dismissed, once, and its screenshot is deleted")
    void close() {
        User admin = jane();
        assertThatThrownBy(() -> service.close("b1", "MAYBE", "", admin, now)).isInstanceOf(SaleException.class);
        BugReport before = new BugReport();
        before.setId("b1");
        before.setScreenshotKey("private/bug-reports/b1.png");
        when(mongo.findAndModify(any(Query.class), any(Update.class), eq(BugReport.class))).thenReturn(before);
        service.close("b1", BugReport.FIXED, "Fixed in 1.0.1", admin, now);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).findAndModify(any(Query.class), update.capture(), eq(BugReport.class));
        assertThat(update.getValue().getUpdateObject().get("$set").toString()).contains("FIXED").contains("Fixed in 1.0.1");
        assertThat(update.getValue().getUpdateObject().get("$unset").toString()).contains("screenshotKey");
        verify(s3).deleteFile("private/bug-reports/b1.png");

        // Already closed
        when(mongo.findAndModify(any(Query.class), any(Update.class), eq(BugReport.class))).thenReturn(null);
        when(mongo.exists(any(Query.class), eq(BugReport.class))).thenReturn(true);
        assertThatThrownBy(() -> service.close("b1", BugReport.FIXED, "", admin, now))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.CONFLICT);
    }

    private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13 };
    private static final byte[] JPEG = { (byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16 };

    @Test
    @DisplayName("a logged-in person's screenshot is stored privately under the report's id")
    void screenshot() {
        BugReport r = service.submit(bug("The play button does nothing"), PNG, jane(), "ip", now);
        assertThat(r.getId()).isNotBlank();
        assertThat(r.getScreenshotKey()).isEqualTo("private/bug-reports/" + r.getId() + ".png");
        verify(s3).uploadPrivateBytes(r.getScreenshotKey(), PNG);
        assertThat(service.submit(bug("The play button does nothing"), JPEG, jane(), "ip", now).getScreenshotKey()).endsWith(".jpg");
    }

    @Test
    @DisplayName("screenshots: not when logged out, not over 5 MB, and only real pictures (checked by content, not name)")
    void screenshotRefused() {
        assertThatThrownBy(() -> service.submit(bug("The play button does nothing"), PNG, null, "ip", now))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        byte[] huge = new byte[BugReportService.MAX_SCREENSHOT_BYTES + 1];
        System.arraycopy(PNG, 0, huge, 0, PNG.length);
        assertThatThrownBy(() -> service.submit(bug("The play button does nothing"), huge, jane(), "ip", now))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.CONTENT_TOO_LARGE);
        byte[] html = "<html><script>alert(1)</script>".getBytes();
        assertThatThrownBy(() -> service.submit(bug("The play button does nothing"), html, jane(), "ip", now))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(s3, never()).uploadPrivateBytes(any(), any());
        verify(mongo, never()).insert(any(BugReport.class));
    }

    @Test
    @DisplayName("if the upload fails, nothing is saved and they're told to try again")
    void uploadFails() {
        org.mockito.Mockito.doThrow(new RuntimeException("S3 down")).when(s3).uploadPrivateBytes(any(), any());
        assertThatThrownBy(() -> service.submit(bug("The play button does nothing"), PNG, jane(), "ip", now))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        verify(mongo, never()).insert(any(BugReport.class));
    }

    @Test
    @DisplayName("the admin list gets short-lived links to screenshots")
    void listLinks() {
        BugReport withPic = new BugReport();
        withPic.setScreenshotKey("private/bug-reports/b1.png");
        when(mongo.find(any(Query.class), eq(BugReport.class))).thenReturn(java.util.List.of(withPic, new BugReport()));
        when(s3.privateViewUrl("private/bug-reports/b1.png", BugReportService.SCREENSHOT_LINK)).thenReturn("https://signed");
        var items = service.list(true, 0, 20);
        assertThat(items.get(0).getScreenshotUrl()).isEqualTo("https://signed");
        assertThat(items.get(1).getScreenshotUrl()).isNull();
    }

    @Test
    @DisplayName("screenshots older than 90 days are deleted, even on open reports")
    void oldScreenshots() {
        BugReport old = new BugReport();
        old.setId("b9");
        old.setScreenshotKey("private/bug-reports/b9.jpg");
        when(mongo.find(any(Query.class), eq(BugReport.class))).thenReturn(java.util.List.of(old));
        assertThat(service.deleteOldScreenshots(now)).isEqualTo(1);
        verify(s3).deleteFile("private/bug-reports/b9.jpg");
        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(BugReport.class));
    }
}
