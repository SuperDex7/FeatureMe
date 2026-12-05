package Feat.FeatureMe.Entity;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Someone reporting a post, comment, profile or message. Keeps a copy of what
 * was reported, so it can still be judged after it's edited or deleted.
 */
@Document(collection = "content_reports")
@CompoundIndexes({
    // One report per person per thing
    @CompoundIndex(name = "reporter_target_idx", def = "{'reporterId': 1, 'type': 1, 'targetId': 1}", unique = true),
    @CompoundIndex(name = "status_time_idx", def = "{'status': 1, 'createdAt': 1}")
})
public class ContentReport {

    public static final String POST = "POST";
    public static final String COMMENT = "COMMENT";
    public static final String PROFILE = "PROFILE";
    public static final String MESSAGE = "MESSAGE";

    /** Something the admin did about it (delete, time out...), kept until the report is closed */
    public record TakenAction(String key, String did, String by, Instant at) { }

    /** A chat message around the reported one, for context */
    public record ContextMessage(String id, String sender, String text, Instant time) { }

    @Id
    private String id;
    private String type;
    /** The post, comment or message id, or the user id for a profile */
    private String targetId;
    /** Whose content it is */
    private String ownerId;
    private String ownerUserName;
    private String reporterId;
    private String reporterUserName;
    private String reason;
    private String details;
    /** Where it is: the post (for posts and comments) */
    private String postId;
    // What it looked like when reported
    private String text;
    private String imageUrl;
    private String bannerUrl;
    /** Messages only: the reported one and up to 5 before it */
    private List<ContextMessage> context;
    private String status;
    /** What's been done so far (the report stays open until resolved or dismissed) */
    private List<TakenAction> actions;
    private Instant createdAt;
    private String note;
    private String closedBy;
    private Instant closedAt;

    public List<TakenAction> getActions() { return actions; }
    public void setActions(List<TakenAction> actions) { this.actions = actions; }
    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getTargetId() { return targetId; }
    public void setTargetId(String targetId) { this.targetId = targetId; }
    public String getOwnerId() { return ownerId; }
    public void setOwnerId(String ownerId) { this.ownerId = ownerId; }
    public String getOwnerUserName() { return ownerUserName; }
    public void setOwnerUserName(String ownerUserName) { this.ownerUserName = ownerUserName; }
    public String getReporterId() { return reporterId; }
    public void setReporterId(String reporterId) { this.reporterId = reporterId; }
    public String getReporterUserName() { return reporterUserName; }
    public void setReporterUserName(String reporterUserName) { this.reporterUserName = reporterUserName; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }
    public String getPostId() { return postId; }
    public void setPostId(String postId) { this.postId = postId; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public String getBannerUrl() { return bannerUrl; }
    public void setBannerUrl(String bannerUrl) { this.bannerUrl = bannerUrl; }
    public List<ContextMessage> getContext() { return context; }
    public void setContext(List<ContextMessage> context) { this.context = context; }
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
