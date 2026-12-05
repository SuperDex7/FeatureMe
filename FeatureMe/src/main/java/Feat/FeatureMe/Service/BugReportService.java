package Feat.FeatureMe.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import org.bson.types.ObjectId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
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
 *
 * Logged-in people can add one screenshot (JPEG, PNG, WebP or HEIC, up to 5 MB).
 * It's kept privately in S3, shown on the admin page through a link that
 * expires, and deleted when the report is closed or after 90 days.
 */
@Service
public class BugReportService {

    static final int MIN_LENGTH = 10;
    static final int MAX_LENGTH = 2000;
    static final int PER_ACCOUNT_PER_DAY = 10;
    static final int PER_NETWORK_PER_DAY = 3;
    static final int LOGGED_OUT_PER_DAY = 100;
    static final int MAX_SCREENSHOT_BYTES = 5 * 1024 * 1024;
    static final Duration KEEP_SCREENSHOTS = Duration.ofDays(90);
    static final Duration SCREENSHOT_LINK = Duration.ofMinutes(15);
    static final String SCREENSHOT_PREFIX = S3Service.PRIVATE_PREFIX + "bug-reports/";
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final MongoTemplate mongo;
    private final S3Service s3;
    private final String salt;

    public BugReportService(MongoTemplate mongo, S3Service s3, @Value("${jwt.secret:}") String salt) {
        this.mongo = mongo;
        this.s3 = s3;
        // Only so the stored network hash can't be matched back to an IP address
        this.salt = salt == null ? "" : salt;
    }

    public record Submission(String description, String page, String platform, String device, String appVersion,
            String contactEmail) { }

    /** @param reporter null when they aren't logged in */
    public BugReport submit(Submission s, User reporter, String ipAddress, Instant now) {
        return submit(s, null, reporter, ipAddress, now);
    }

    /**
     * @param screenshot the picture's bytes, or null
     * @param reporter null when they aren't logged in (then no screenshot is allowed)
     */
    public BugReport submit(Submission s, byte[] screenshot, User reporter, String ipAddress, Instant now) {
        String extension = null;
        if (screenshot != null && screenshot.length > 0) {
            if (reporter == null) throw new SaleException(HttpStatus.UNAUTHORIZED, "Log in to add a screenshot.");
            if (screenshot.length > MAX_SCREENSHOT_BYTES) {
                throw new SaleException(HttpStatus.CONTENT_TOO_LARGE, "That screenshot is too big. Use one under 5 MB.");
            }
            extension = imageType(screenshot);
            if (extension == null) throw new SaleException(HttpStatus.BAD_REQUEST, "The screenshot has to be a JPEG, PNG, WebP or HEIC picture.");
        }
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
        if (extension != null) {
            // Upload first, under the report's own id, so a saved report never points at a missing picture
            r.setId(new ObjectId().toHexString());
            String key = SCREENSHOT_PREFIX + r.getId() + "." + extension;
            try {
                s3.uploadPrivateBytes(key, screenshot);
            } catch (RuntimeException e) {
                throw new SaleException(HttpStatus.SERVICE_UNAVAILABLE, "Couldn't upload the screenshot. Try again, or send it without one.");
            }
            r.setScreenshotKey(key);
        }
        return mongo.insert(r);
    }

    /** What kind of picture this really is, from its first bytes (not its name); null if none we take */
    static String imageType(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpg";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
            && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A) return "png";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
            && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        if (b.length >= 12 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') {
            String brand = new String(b, 8, 4, StandardCharsets.US_ASCII);
            if (List.of("heic", "heix", "heim", "heis", "mif1", "msf1").contains(brand)) return "heic";
        }
        return null;
    }

    private void deleteScreenshot(String key) {
        if (key == null || !key.startsWith(SCREENSHOT_PREFIX)) return;
        s3.deleteFile(key);
    }

    /** Daily: screenshots older than 90 days are deleted, even on reports still open */
    @Scheduled(initialDelay = 600_000, fixedDelay = 86_400_000)
    public void deleteOldScreenshots() {
        deleteOldScreenshots(Instant.now());
    }

    int deleteOldScreenshots(Instant now) {
        List<BugReport> old = mongo.find(new Query(Criteria.where("screenshotKey").ne(null)
            .and("createdAt").lt(now.minus(KEEP_SCREENSHOTS))).limit(500), BugReport.class);
        for (BugReport r : old) {
            deleteScreenshot(r.getScreenshotKey());
            mongo.updateFirst(new Query(Criteria.where("_id").is(r.getId())), new Update().unset("screenshotKey"), BugReport.class);
        }
        return old.size();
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
        List<BugReport> items = mongo.find(new Query(which).with(Sort.by(open ? Sort.Direction.ASC : Sort.Direction.DESC,
            open ? "createdAt" : "closedAt")).skip((long) page * size).limit(size), BugReport.class);
        for (BugReport r : items) {
            if (r.getScreenshotKey() == null) continue;
            try {
                r.setScreenshotUrl(s3.privateViewUrl(r.getScreenshotKey(), SCREENSHOT_LINK));
            } catch (RuntimeException e) {
                // The report still shows; just without its picture
            }
        }
        return items;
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
        BugReport before = mongo.findAndModify(
            new Query(Criteria.where("_id").is(id).and("status").is(BugReport.OPEN)),
            new Update().set("status", outcome).set("note", text.length() > 1000 ? text.substring(0, 1000) : text)
                .set("closedBy", admin.getUserName()).set("closedAt", now).unset("screenshotKey"),
            BugReport.class);
        long changed = before == null ? 0 : 1;
        // Done with it: the screenshot isn't kept once the report is closed
        if (before != null) deleteScreenshot(before.getScreenshotKey());
        if (changed == 0) {
            boolean exists = mongo.exists(new Query(Criteria.where("_id").is(id)), BugReport.class);
            throw exists ? new SaleException(HttpStatus.CONFLICT, "This bug report was already closed.")
                : new SaleException(HttpStatus.NOT_FOUND, "Bug report not found.");
        }
    }
}
