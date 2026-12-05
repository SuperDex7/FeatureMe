package Feat.FeatureMe.Service;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import com.resend.Resend;
import com.resend.services.emails.model.CreateEmailOptions;

import Feat.FeatureMe.Entity.User;

/**
 * The "FeatureMe is live" email to everyone who reserved a username before launch.
 * An admin sends it from the admin page once it's open. Each person gets it once:
 * they're marked before the email goes out, so pressing the button twice (or two
 * admins at once) never sends it twice.
 */
@Service
public class LaunchEmailService {

    private static final Logger log = LoggerFactory.getLogger(LaunchEmailService.class);
    // Resend allows a few emails a second; stay under it
    private static final long PAUSE_MS = 600;

    private final MongoTemplate mongo;
    private final LaunchGate gate;
    private final String resendKey;
    private final String siteUrl;
    private volatile boolean sending;

    public LaunchEmailService(MongoTemplate mongo, LaunchGate gate, @Value("${resend.api.key:}") String resendKey,
            @Value("${app.frontend-url:https://featureme.co}") String siteUrl) {
        this.mongo = mongo;
        this.gate = gate;
        this.resendKey = resendKey;
        this.siteUrl = siteUrl;
    }

    static Query waiting() {
        return new Query(Criteria.where("reservedAt").exists(true).and("launchEmailSentAt").exists(false));
    }

    public record Status(long reserved, long waiting, boolean open, boolean sending, String launchAt) { }

    public Status status(Instant now) {
        long reserved = mongo.count(new Query(Criteria.where("reservedAt").exists(true)), User.class);
        return new Status(reserved, mongo.count(waiting(), User.class), gate.isOpen(now), sending,
            gate.launchAt() == null ? null : gate.launchAt().toString());
    }

    /** Starts sending (in the background); returns how many are waiting */
    public long sendAll(Instant now) {
        if (!gate.isOpen(now)) {
            throw new SaleException(HttpStatus.CONFLICT, "FeatureMe isn't open yet. Send this once it is.");
        }
        if (resendKey.isBlank()) throw new SaleException(HttpStatus.SERVICE_UNAVAILABLE, "Email isn't set up on this server.");
        long count = mongo.count(waiting(), User.class);
        if (count == 0 || sending) return count;
        sending = true;
        Thread worker = new Thread(this::sendWaiting, "launch-email");
        worker.setDaemon(true);
        worker.start();
        return count;
    }

    void sendWaiting() {
        Resend resend = new Resend(resendKey);
        int sent = 0;
        int failed = 0;
        try {
            while (true) {
                // Claim one person first, so nobody is emailed twice
                User next = mongo.findAndModify(waiting(), new Update().set("launchEmailSentAt", Instant.now()),
                    FindAndModifyOptions.options().returnNew(true), User.class);
                if (next == null) break;
                if (next.getEmail() == null || next.getEmail().isBlank()) continue;
                try {
                    resend.emails().send(CreateEmailOptions.builder()
                        .from("FeatureMe <Signup@featureme.co>")
                        .to(next.getEmail())
                        .subject("FeatureMe is live, @" + next.getUserName())
                        .html(html(next.getUserName()))
                        .build());
                    sent++;
                } catch (Exception e) {
                    failed++;
                    // Let it be tried again next time the button is pressed
                    mongo.updateFirst(new Query(Criteria.where("_id").is(next.getId())),
                        new Update().unset("launchEmailSentAt"), User.class);
                    log.warn("Launch email to user {} failed: {}", next.getId(), e.getMessage());
                }
                Thread.sleep(PAUSE_MS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            sending = false;
            log.info("Launch emails: {} sent, {} failed", sent, failed);
        }
    }

    String html(String userName) {
        String name = HtmlUtils.htmlEscape(userName == null ? "" : userName);
        String login = HtmlUtils.htmlEscape(siteUrl + "/login");
        return "<div style=\"font-family:Arial,Helvetica,sans-serif;max-width:520px;margin:0 auto;color:#16181d\">"
            + "<h1 style=\"font-size:24px;margin:0 0 12px\">FeatureMe is live</h1>"
            + "<p style=\"font-size:16px;line-height:1.5\">You reserved <strong>@" + name + "</strong> before launch. "
            + "It's yours, and FeatureMe is now open.</p>"
            + "<p style=\"font-size:16px;line-height:1.5\">Post your first track, find artists to feature, and say hi.</p>"
            + "<p style=\"margin:24px 0\"><a href=\"" + login + "\" style=\"background:#8f7ef5;color:#0e0f13;"
            + "padding:12px 20px;border-radius:10px;text-decoration:none;font-weight:bold\">Log in to FeatureMe</a></p>"
            + "<p style=\"font-size:13px;color:#6b7080\">You're getting this once because you signed up for FeatureMe "
            + "before it opened.</p></div>";
    }
}
