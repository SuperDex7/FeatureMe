package Feat.FeatureMe.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** What an admin did, kept so there's a record (and so others can see it) */
@Document(collection = "admin_actions")
public class AdminAction {

    @Id
    private String id;
    /** e.g. TIMEOUT, TIMEOUT_ENDED, BAN, UNBAN, HOLD_POST, RELEASE_POST, DELETE_POST */
    private String action;
    /** USER or POST */
    private String targetType;
    @Indexed
    private String targetId;
    private String targetName;
    private String reason;
    private String detail;
    private String byUserName;
    @Indexed
    private Instant at;

    public AdminAction() { }

    public AdminAction(String action, String targetType, String targetId, String targetName, String reason,
            String detail, String byUserName, Instant at) {
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.targetName = targetName;
        this.reason = reason;
        this.detail = detail;
        this.byUserName = byUserName;
        this.at = at;
    }

    public String getId() { return id; }
    public String getAction() { return action; }
    public String getTargetType() { return targetType; }
    public String getTargetId() { return targetId; }
    public String getTargetName() { return targetName; }
    public String getReason() { return reason; }
    public String getDetail() { return detail; }
    public String getByUserName() { return byUserName; }
    public Instant getAt() { return at; }
}
