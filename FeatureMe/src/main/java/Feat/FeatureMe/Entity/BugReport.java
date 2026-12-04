package Feat.FeatureMe.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Someone telling us something is broken ("Report a bug" in the website footer
 * and the app's Settings). Shown on the admin page. People who aren't logged in
 * can send one too (a login problem is a bug); they're limited per network.
 */
@Document(collection = "bug_reports")
@CompoundIndexes({
    @CompoundIndex(name = "status_time_idx", def = "{'status': 1, 'createdAt': 1}"),
    @CompoundIndex(name = "reporter_time_idx", def = "{'reporterId': 1, 'createdAt': -1}"),
    @CompoundIndex(name = "network_time_idx", def = "{'networkHash': 1, 'createdAt': -1}"),
    @CompoundIndex(name = "screenshot_time_idx", def = "{'screenshotKey': 1, 'createdAt': 1}")
})
public class BugReport {

    public static final String OPEN = "OPEN";
    public static final String FIXED = "FIXED";
    public static final String DISMISSED = "DISMISSED";

    @Id
    private String id;
    /** What went wrong, in their words */
    private String description;
    /** The page or screen they were on, e.g. /post/123 */
    private String page;
    /** "web" or "ios" */
    private String platform;
    /** Browser / phone and app version, to help reproduce it */
    private String device;
    private String appVersion;
    /** Who sent it, if logged in */
    private String reporterId;
    private String reporterUserName;
    /** For a reply when they weren't logged in (optional) */
    private String contactEmail;
    /** Where their screenshot is in S3 (private/bug-reports/...), if they added one */
    private String screenshotKey;
    /** A short-lived link to the screenshot, made for the admin page (not stored) */
    @org.springframework.data.annotation.Transient
    private String screenshotUrl;
    /** A hash of their IP address, only to limit how many someone can send */
    private String networkHash;
    private String status;
    private Instant createdAt;
    private String note;
    private String closedBy;
    private Instant closedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getPage() { return page; }
    public void setPage(String page) { this.page = page; }
    public String getPlatform() { return platform; }
    public void setPlatform(String platform) { this.platform = platform; }
    public String getDevice() { return device; }
    public void setDevice(String device) { this.device = device; }
    public String getAppVersion() { return appVersion; }
    public void setAppVersion(String appVersion) { this.appVersion = appVersion; }
    public String getReporterId() { return reporterId; }
    public void setReporterId(String reporterId) { this.reporterId = reporterId; }
    public String getReporterUserName() { return reporterUserName; }
    public void setReporterUserName(String reporterUserName) { this.reporterUserName = reporterUserName; }
    public String getContactEmail() { return contactEmail; }
    public void setContactEmail(String contactEmail) { this.contactEmail = contactEmail; }
    /** Never sent to the admin page */
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getNetworkHash() { return networkHash; }
    public void setNetworkHash(String networkHash) { this.networkHash = networkHash; }
    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getScreenshotKey() { return screenshotKey; }
    public void setScreenshotKey(String screenshotKey) { this.screenshotKey = screenshotKey; }
    public String getScreenshotUrl() { return screenshotUrl; }
    public void setScreenshotUrl(String screenshotUrl) { this.screenshotUrl = screenshotUrl; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getClosedBy() { return closedBy; }
    public void setClosedBy(String closedBy) { this.closedBy = closedBy; }
    public Instant getClosedAt() { return closedAt; }
    public void setClosedAt(Instant closedAt) { this.closedAt = closedAt; }
}
