package Feat.FeatureMe.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A checkout someone may still pay, so it can be closed if the licence stops
 * being for sale. MongoDB deletes it after it runs out (deleteAt).
 */
@Document(collection = "open_checkouts")
public class OpenCheckout {

    @Id
    private String sessionId;
    private String postId;
    private String tier;
    private Instant deleteAt;

    public OpenCheckout() { }

    public OpenCheckout(String sessionId, String postId, String tier, Instant deleteAt) {
        this.sessionId = sessionId;
        this.postId = postId;
        this.tier = tier;
        this.deleteAt = deleteAt;
    }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }
    public String getPostId() { return postId; }
    public void setPostId(String postId) { this.postId = postId; }
    public String getTier() { return tier; }
    public void setTier(String tier) { this.tier = tier; }
    public Instant getDeleteAt() { return deleteAt; }
    public void setDeleteAt(Instant deleteAt) { this.deleteAt = deleteAt; }
}
