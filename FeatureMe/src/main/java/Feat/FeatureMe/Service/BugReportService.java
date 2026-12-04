package Feat.FeatureMe.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import Feat.FeatureMe.Entity.BugReport;
import Feat.FeatureMe.Entity.User;

/**
 * "Report a bug": stored for the admin page, never emailed (so a flood can't
 * reach an inbox). Limits keep it from being flooded anyway: 10 a day per
 * account, 3 a day per network for people who aren't logged in, and at most
 * 100 a day from logged-out people altogether.
 */
@Service
public class BugReportService {

    static final int MIN_LENGTH = 10;
    static final int MAX_LENGTH = 2000;
    static final int PER_ACCOUNT_PER_DAY = 10;
    static final int PER_NETWORK_PER_DAY = 3;
    static final int LOGGED_OUT_PER_DAY = 100;
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final MongoTemplate mongo;
    private final String salt;

    public BugReportService(MongoTemplate mongo, @Value("${jwt.secret:}") String salt) {
        this.mongo = mongo;
        // Only so the stored network hash can't be matched back to an IP address
        this.salt = salt == null ? "" : salt;
    }

    public record Submission(String description, String page, String platform, String device, String appVersion,
            String contactEmail) { }

    /** @param reporter null when they aren't logged in */
    public BugReport submit(Submission s, User reporter, String ipAddress, Instant now) {
        String description = s == null || s.description() == null ? "" : s.description().strip();
        if (description.length() < MIN_LENGTH) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Tell us a bit more about what went wrong.");
        }
        if (description.length() > MAX_LENGTH) description = description.substring(0, MAX_LENGTH);
        String network = networkHash(ipAddress);
        Instant dayAgo = now.minus(Duration.ofDays(1));
        if (reporter != null) {
            long today = mongo.count(new Query(Criteria.where("reporterId").is(reporter.getId()).and("createdAt").gte(dayAgo)), BugReport.class);
            if (today >= PER_ACCOUNT_PER_DAY) {
                throw new SaleException(HttpStatus.TOO_MANY_REQUESTS, "You've sent a lot of bug reports today. Thanks! Try again tomorrow.");
            }
        } else {
            long fromNetwork = mongo.count(new Query(Criteria.where("networkHash").is(network).and("reporterId").is(null)
                .and("createdAt").gte(dayAgo)), BugReport.class);
            long allLoggedOut = mongo.count(new Query(Criteria.where("reporterId").is(null).and("createdAt").gte(dayAgo)), BugReport.class);
            if (fromNetwork >= PER_NETWORK_PER_DAY || allLoggedOut >= LOGGED_OUT_PER_DAY) {
                throw new SaleException(HttpStatus.TOO_MANY_REQUESTS, "We can't take more reports right now. Log in, or try again tomorrow.");
            }
        }

        BugReport r = new BugReport();
        r.setDescription(description);
        r.setPage(trim(s.page(), 300));
        r.setPlatform("ios".equals(s.platform()) ? "ios" : "web");
        r.setDevice(trim(s.device(), 300));
        r.setAppVersion(trim(s.appVersion(), 50));
        if (reporter != null) {
            r.setReporterId(reporter.getId());
            r.setReporterUserName(reporter.getUserName());
        } else {
            String email = trim(s.contactEmail(), 200);
            r.setContactEmail(email != null && EMAIL.matcher(email).matches() ? email : null);
        }
        r.setNetworkHash(network);
        r.setStatus(BugReport.OPEN);
        r.setCreatedAt(now);
        return mongo.insert(r);
    }

    private static String trim(String value, int max) {
        if (value == null) return null;
        String t = value.strip();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max) : t;
    }

    String networkHash(String ip) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest((salt + "|" + (ip == null ? "" : ip)).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (Exception e) {
            return "unknown";
        }
    }

    // ---- Admin page ------------------------------------------------------------

    /** Open ones oldest first; closed ones newest first */
    public List<BugReport> list(boolean open, int page, int size) {
        Criteria which = open ? Criteria.where("status").is(BugReport.OPEN) : Criteria.where("status").ne(BugReport.OPEN);
        return mongo.find(new Query(which).with(Sort.by(open ? Sort.Direction.ASC : Sort.Direction.DESC,
            open ? "createdAt" : "closedAt")).skip((long) page * size).limit(size), BugReport.class);
    }

    public long openCount() {
        return mongo.count(new Query(Criteria.where("status").is(BugReport.OPEN)), BugReport.class);
    }

    /** outcome: FIXED or DISMISSED (not a bug, can't reproduce, spam) */
    public void close(String id, String outcome, String note, User admin, Instant now) {
        if (!BugReport.FIXED.equals(outcome) && !BugReport.DISMISSED.equals(outcome)) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Choose fixed or dismissed.");
        }
        String text = note == null ? "" : note.strip();
        long changed = mongo.updateFirst(
            new Query(Criteria.where("_id").is(id).and("status").is(BugReport.OPEN)),
            new Update().set("status", outcome).set("note", text.length() > 1000 ? text.substring(0, 1000) : text)
                .set("closedBy", admin.getUserName()).set("closedAt", now),
            BugReport.class).getModifiedCount();
        if (changed == 0) {
            boolean exists = mongo.exists(new Query(Criteria.where("_id").is(id)), BugReport.class);
            throw exists ? new SaleException(HttpStatus.CONFLICT, "This bug report was already closed.")
                : new SaleException(HttpStatus.NOT_FOUND, "Bug report not found.");
        }
    }
}
