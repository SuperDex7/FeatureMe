package Feat.FeatureMe.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** One person blocking another. By user name, like follows (user names don't change). */
@Document(collection = "blocks")
@CompoundIndex(name = "blocker_blocked_idx", def = "{'blocker': 1, 'blocked': 1}", unique = true)
public class Block {

    @Id
    private String id;
    private String blocker;
    /** Also looked up on its own: "who has blocked me" */
    @Indexed
    private String blocked;
    private Instant createdAt;

    public Block() { }

    public Block(String blocker, String blocked, Instant createdAt) {
        this.blocker = blocker;
        this.blocked = blocked;
        this.createdAt = createdAt;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getBlocker() { return blocker; }
    public void setBlocker(String blocker) { this.blocker = blocker; }
    public String getBlocked() { return blocked; }
    public void setBlocked(String blocked) { this.blocked = blocked; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
