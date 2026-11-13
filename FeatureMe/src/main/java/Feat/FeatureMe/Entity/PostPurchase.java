package Feat.FeatureMe.Entity;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One paid purchase of a post. Written once by the Stripe webhook when the
 * payment succeeds (keyed by the Checkout Session, so a repeated webhook can't
 * record it twice) and only changed afterwards by refunds and disputes.
 *
 * The title and download file are copied in at purchase time, so buyers keep
 * their download even if the post is later deleted.
 */
@Document(collection = "post_purchases")
public class PostPurchase {

    public static final String PAID = "PAID";
    public static final String REFUNDED = "REFUNDED";
    public static final String DISPUTED = "DISPUTED";

    @Id
    private String id;

    private String checkoutSessionId;
    private String paymentIntentId;

    private String postId;
    private String postTitle;
    private String downloadKey;
    private String downloadFileName;

    private String buyerId;
    private String buyerUserName;
    private String sellerId;
    private String sellerUserName;
    private String sellerAccountId;

    // US cents
    private long priceCents;
    private long serviceFeeCents;
    private long platformCutCents;
    private long sellerCents;
    private String currency;

    private String status;
    private Instant createdAt;
    private Instant updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getCheckoutSessionId() { return checkoutSessionId; }
    public void setCheckoutSessionId(String checkoutSessionId) { this.checkoutSessionId = checkoutSessionId; }
    public String getPaymentIntentId() { return paymentIntentId; }
    public void setPaymentIntentId(String paymentIntentId) { this.paymentIntentId = paymentIntentId; }
    public String getPostId() { return postId; }
    public void setPostId(String postId) { this.postId = postId; }
    public String getPostTitle() { return postTitle; }
    public void setPostTitle(String postTitle) { this.postTitle = postTitle; }
    public String getDownloadKey() { return downloadKey; }
    public void setDownloadKey(String downloadKey) { this.downloadKey = downloadKey; }
    public String getDownloadFileName() { return downloadFileName; }
    public void setDownloadFileName(String downloadFileName) { this.downloadFileName = downloadFileName; }
    public String getBuyerId() { return buyerId; }
    public void setBuyerId(String buyerId) { this.buyerId = buyerId; }
    public String getBuyerUserName() { return buyerUserName; }
    public void setBuyerUserName(String buyerUserName) { this.buyerUserName = buyerUserName; }
    public String getSellerId() { return sellerId; }
    public void setSellerId(String sellerId) { this.sellerId = sellerId; }
    public String getSellerUserName() { return sellerUserName; }
    public void setSellerUserName(String sellerUserName) { this.sellerUserName = sellerUserName; }
    public String getSellerAccountId() { return sellerAccountId; }
    public void setSellerAccountId(String sellerAccountId) { this.sellerAccountId = sellerAccountId; }
    public long getPriceCents() { return priceCents; }
    public void setPriceCents(long priceCents) { this.priceCents = priceCents; }
    public long getServiceFeeCents() { return serviceFeeCents; }
    public void setServiceFeeCents(long serviceFeeCents) { this.serviceFeeCents = serviceFeeCents; }
    public long getPlatformCutCents() { return platformCutCents; }
    public void setPlatformCutCents(long platformCutCents) { this.platformCutCents = platformCutCents; }
    public long getSellerCents() { return sellerCents; }
    public void setSellerCents(long sellerCents) { this.sellerCents = sellerCents; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
