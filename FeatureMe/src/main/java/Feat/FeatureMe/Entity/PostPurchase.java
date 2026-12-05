package Feat.FeatureMe.Entity;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * One paid purchase of a post. Written once by the Stripe webhook when the
 * payment succeeds (keyed by the Checkout Session, so a repeated webhook can't
 * record it twice) and only changed afterwards by refunds and disputes.
 *
 * The title, licence and files are copied in at purchase time, so buyers keep
 * their files (and the terms they bought) even if the post later changes or is
 * deleted.
 */
@Document(collection = "post_purchases")
public class PostPurchase {

    public static final String PAID = "PAID";
    public static final String REFUNDED = "REFUNDED";
    public static final String DISPUTED = "DISPUTED";

    /** Where it was paid: null for Stripe (featureme.co), APPLE for in-app purchase on iPhone */
    public static final String SOURCE_APPLE = "APPLE";
    /** Apple sales use this prefix in place of Stripe's ids, so they never clash */
    public static final String APPLE_ID_PREFIX = "apple:";

    @Id
    private String id;

    private String checkoutSessionId;
    private String paymentIntentId;
    private String source;
    /** In-app purchases: Apple's transaction id and product */
    private String appleTransactionId;
    private String appleProductId;

    private String postId;
    private String postTitle;
    /** LicenseTier name */
    private String tier;
    /** The licence wording as it was when bought (printed on the PDF) */
    private LicenseText license;
    // Private S3 files this licence delivers (null when not included)
    private String mp3Key;
    private String mp3FileName;
    private String wavKey;
    private String wavFileName;
    private String stemsKey;
    private String stemsFileName;

    private String buyerId;
    private String buyerUserName;
    /** The name the buyer paid with, for the licence */
    private String buyerName;
    /** Version of the buyer terms ticked at checkout (null if the checkbox was off) */
    private String acceptedTermsVersion;
    private String sellerId;
    private String sellerUserName;
    private String sellerAccountId;

    // US cents
    private long priceCents;
    private long serviceFeeCents;
    private long platformCutCents;
    /** The author's part (for a split sale, after the featured artists' shares) */
    private long sellerCents;
    /** Everyone's part, author first, paid by transfers after the hold (null on sales made before that) */
    private List<SaleShare> shares;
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
    public String getAcceptedTermsVersion() { return acceptedTermsVersion; }
    public void setAcceptedTermsVersion(String acceptedTermsVersion) { this.acceptedTermsVersion = acceptedTermsVersion; }
    public String getPostId() { return postId; }
    public void setPostId(String postId) { this.postId = postId; }
    public String getPostTitle() { return postTitle; }
    public void setPostTitle(String postTitle) { this.postTitle = postTitle; }
    public LicenseText getLicense() { return license; }
    public void setLicense(LicenseText license) { this.license = license; }
    public String getTier() { return tier; }
    public void setTier(String tier) { this.tier = tier; }
    public String getMp3Key() { return mp3Key; }
    public void setMp3Key(String mp3Key) { this.mp3Key = mp3Key; }
    public String getMp3FileName() { return mp3FileName; }
    public void setMp3FileName(String mp3FileName) { this.mp3FileName = mp3FileName; }
    public String getWavKey() { return wavKey; }
    public void setWavKey(String wavKey) { this.wavKey = wavKey; }
    public String getWavFileName() { return wavFileName; }
    public void setWavFileName(String wavFileName) { this.wavFileName = wavFileName; }
    public String getStemsKey() { return stemsKey; }
    public void setStemsKey(String stemsKey) { this.stemsKey = stemsKey; }
    public String getStemsFileName() { return stemsFileName; }
    public void setStemsFileName(String stemsFileName) { this.stemsFileName = stemsFileName; }
    public String getBuyerName() { return buyerName; }
    public void setBuyerName(String buyerName) { this.buyerName = buyerName; }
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
    public List<SaleShare> getShares() { return shares; }
    public void setShares(List<SaleShare> shares) { this.shares = shares; }
    public boolean paidByTransfers() { return shares != null && !shares.isEmpty(); }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public boolean paidThroughApple() { return SOURCE_APPLE.equals(source); }
    public String getAppleTransactionId() { return appleTransactionId; }
    public void setAppleTransactionId(String appleTransactionId) { this.appleTransactionId = appleTransactionId; }
    public String getAppleProductId() { return appleProductId; }
    public void setAppleProductId(String appleProductId) { this.appleProductId = appleProductId; }

    /** What this person earns from the sale, as its author or a featured artist */
    public long centsFor(String userId) {
        if (userId.equals(sellerId)) return sellerCents;
        return !paidByTransfers() ? 0 : shares.stream().filter(s -> userId.equals(s.getUserId()))
            .mapToLong(SaleShare::getCents).sum();
    }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
