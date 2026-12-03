package Feat.FeatureMe.Entity;

import java.time.Instant;
import java.util.Map;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A licence the app is about to buy with Apple in-app purchase. Its id goes
 * into the purchase as Apple's appAccountToken, so when Apple's signed
 * transaction comes back the server knows which post, licence and buyer it
 * was for, with the details checked when it was offered. MongoDB deletes it
 * after deleteAt.
 */
@Document(collection = "apple_licence_offers")
public class AppleLicenceOffer {

    @Id
    private String id;
    private String buyerId;
    private String postId;
    private String tier;
    private String productId;
    /** What Apple charges for the product (US price), in cents */
    private long storePriceCents;
    /** The sale details, as for a Stripe checkout */
    private Map<String, String> metadata;
    private Instant createdAt;
    private Instant deleteAt;

    public AppleLicenceOffer() { }

    public AppleLicenceOffer(String id, String buyerId, String postId, String tier, String productId,
            long storePriceCents, Map<String, String> metadata, Instant createdAt, Instant deleteAt) {
        this.id = id;
        this.buyerId = buyerId;
        this.postId = postId;
        this.tier = tier;
        this.productId = productId;
        this.storePriceCents = storePriceCents;
        this.metadata = metadata;
        this.createdAt = createdAt;
        this.deleteAt = deleteAt;
    }

    public String getId() { return id; }
    public String getBuyerId() { return buyerId; }
    public String getPostId() { return postId; }
    public String getTier() { return tier; }
    public String getProductId() { return productId; }
    public long getStorePriceCents() { return storePriceCents; }
    public Map<String, String> getMetadata() { return metadata; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getDeleteAt() { return deleteAt; }
}
