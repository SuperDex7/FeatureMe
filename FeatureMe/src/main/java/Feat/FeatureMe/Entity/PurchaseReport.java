package Feat.FeatureMe.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A buyer saying what they bought isn't what was advertised (wrong song,
 * broken or empty file, stolen beat). One per buyer per post; reviewed by
 * hand, with refunds done from the Stripe dashboard.
 */
@Document(collection = "purchase_reports")
@CompoundIndex(name = "reporter_post_idx", def = "{'reporterId': 1, 'postId': 1}", unique = true)
public class PurchaseReport {

    public static final String OPEN = "OPEN";
    /** Acted on (e.g. refunded) */
    public static final String RESOLVED = "RESOLVED";
    /** Looked at; nothing wrong */
    public static final String DISMISSED = "DISMISSED";

    @Id
    private String id;
    private String postId;
    private String postTitle;
    private String reporterId;
    private String reporterUserName;
    private String sellerId;
    private String sellerUserName;
    private String reason;
    private String details;
    private String status;
    private Instant createdAt;
    // Set when an admin closes it
    private String note;
    private String closedBy;
    private Instant closedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPostId() { return postId; }
    public void setPostId(String postId) { this.postId = postId; }
    public String getPostTitle() { return postTitle; }
    public void setPostTitle(String postTitle) { this.postTitle = postTitle; }
    public String getReporterId() { return reporterId; }
    public void setReporterId(String reporterId) { this.reporterId = reporterId; }
    public String getReporterUserName() { return reporterUserName; }
    public void setReporterUserName(String reporterUserName) { this.reporterUserName = reporterUserName; }
    public String getSellerId() { return sellerId; }
    public void setSellerId(String sellerId) { this.sellerId = sellerId; }
    public String getSellerUserName() { return sellerUserName; }
    public void setSellerUserName(String sellerUserName) { this.sellerUserName = sellerUserName; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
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
