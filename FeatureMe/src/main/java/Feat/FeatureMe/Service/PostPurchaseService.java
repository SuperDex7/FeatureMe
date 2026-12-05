package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.EnumSet;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;

import com.mongodb.client.result.UpdateResult;

import Feat.FeatureMe.Dto.NotificationsDTO;
import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.SaleShare;

/**
 * Purchase records. Every write is a single atomic MongoDB update, and a
 * purchase is keyed by its Stripe Checkout Session, so Stripe delivering the
 * same webhook twice (which it does) records the sale once.
 */
@Service
public class PostPurchaseService {

    /** Metadata keys put on the Checkout Session (and read back from the webhook) */
    public static final String KIND = "kind";
    public static final String KIND_POST = "post_purchase";

    private final MongoTemplate mongoTemplate;
    private final NotificationService notificationService;

    public PostPurchaseService(MongoTemplate mongoTemplate, NotificationService notificationService) {
        this.mongoTemplate = mongoTemplate;
        this.notificationService = notificationService;
    }

    /**
     * Records a paid checkout and counts the sale on the post. Everything
     * except the Stripe ids, the buyer's name and their tick comes from the metadata the
     * server put on the session when it was created, so nothing here is taken
     * from the buyer.
     *
     * @param now when it was paid
     * @return true if this call recorded it, false if it was already recorded
     */
    public boolean recordPaid(String checkoutSessionId, String paymentIntentId, Map<String, String> metadata,
            String buyerName, boolean termsAccepted, Instant now) {
        Query query = new Query(Criteria.where("checkoutSessionId").is(checkoutSessionId));
        LicenseTier licensed = LicenseTier.parse(metadata.get("tier"));
        Update update = new Update()
            .setOnInsert("checkoutSessionId", checkoutSessionId)
            .setOnInsert("paymentIntentId", paymentIntentId)
            .setOnInsert("postId", metadata.get("postId"))
            .setOnInsert("postTitle", metadata.get("postTitle"))
            .setOnInsert("tier", metadata.get("tier"))
            // A copy of the wording, so later template changes don't rewrite this buyer's licence
            .setOnInsert("license", licensed == null ? null : licensed.text(metadata.get("sellerUserName")))
            .setOnInsert("mp3Key", metadata.get("mp3Key"))
            .setOnInsert("mp3FileName", metadata.get("mp3FileName"))
            .setOnInsert("wavKey", metadata.get("wavKey"))
            .setOnInsert("wavFileName", metadata.get("wavFileName"))
            .setOnInsert("stemsKey", metadata.get("stemsKey"))
            .setOnInsert("stemsFileName", metadata.get("stemsFileName"))
            .setOnInsert("buyerId", metadata.get("buyerId"))
            .setOnInsert("buyerUserName", metadata.get("buyerUserName"))
            .setOnInsert("buyerName", buyerName)
            .setOnInsert("acceptedTermsVersion", termsAccepted ? metadata.get("termsVersion") : null)
            .setOnInsert("sellerId", metadata.get("sellerId"))
            .setOnInsert("sellerUserName", metadata.get("sellerUserName"))
            .setOnInsert("sellerAccountId", metadata.get("sellerAccountId"))
            .setOnInsert("priceCents", parseCents(metadata.get("priceCents")))
            .setOnInsert("serviceFeeCents", parseCents(metadata.get("serviceFeeCents")))
            .setOnInsert("platformCutCents", parseCents(metadata.get("platformCutCents")))
            .setOnInsert("sellerCents", parseCents(metadata.get("sellerCents")))
            .setOnInsert("shares", sharesFrom(metadata))
            .setOnInsert("currency", metadata.getOrDefault("currency", "usd"))
            .setOnInsert("source", metadata.get("source"))
            .setOnInsert("appleTransactionId", metadata.get("appleTransactionId"))
            .setOnInsert("appleProductId", metadata.get("appleProductId"))
            .setOnInsert("status", PostPurchase.PAID)
            .setOnInsert("createdAt", now)
            .setOnInsert("updatedAt", now);
        boolean inserted;
        try {
            UpdateResult result = mongoTemplate.upsert(query, update, PostPurchase.class);
            inserted = result.getUpsertedId() != null;
        } catch (DuplicateKeyException e) {
            // The same webhook arriving twice at once: the other one recorded it
            inserted = false;
        }
        if (inserted) {
            changeSalesCount(metadata.get("postId"), 1);
            String seller = metadata.get("sellerUserName");
            String buyer = metadata.get("buyerUserName");
            LicenseTier tier = LicenseTier.parse(metadata.get("tier"));
            if (seller != null && buyer != null) {
                notificationService.notify(seller, metadata.get("postId"), buyer,
                    buyer + " bought " + (tier == null ? "" : "the " + tier.displayName() + " of ")
                        + "'" + metadata.get("postTitle") + "'", NotificationsDTO.NotiType.POST, PushService.Kind.SALES);
            }
            List<SaleShare> shares = sharesFrom(metadata);
            if (shares != null) {
                for (SaleShare share : shares) {
                    if (share.getUserId().equals(metadata.get("sellerId"))) continue;
                    notificationService.notify(share.getUserName(), metadata.get("postId"), seller,
                        "You earned " + LicensePdf.dollars(share.getCents()) + " from a sale of '"
                            + metadata.get("postTitle") + "'", NotificationsDTO.NotiType.POST, PushService.Kind.SALES);
                }
            }
        }
        return inserted;
    }

    /** Metadata for a share: "userId|accountId|cents|userName", under share0, share1, ... */
    public static String shareMetadata(SaleShare s) {
        return s.getUserId() + "|" + s.getAccountId() + "|" + s.getCents() + "|" + s.getUserName();
    }

    static List<SaleShare> sharesFrom(Map<String, String> metadata) {
        List<SaleShare> shares = new java.util.ArrayList<>();
        for (int i = 0; metadata.get("share" + i) != null; i++) {
            String[] parts = metadata.get("share" + i).split("\\|", 4);
            shares.add(new SaleShare(parts[0], parts[3], parts[1], parseCents(parts[2])));
        }
        return shares.isEmpty() ? null : shares;
    }

    public List<PostPurchase> byPaymentIntent(String paymentIntentId) {
        if (paymentIntentId == null) return List.of();
        return mongoTemplate.find(new Query(Criteria.where("paymentIntentId").is(paymentIntentId)), PostPurchase.class);
    }

    /** Paid sales up to this time with someone still to be paid (disputed and refunded ones wait or never pay) */
    public List<PostPurchase> sharesDue(Instant soldBefore) {
        return sharesDue(soldBefore, soldBefore);
    }

    /**
     * The same, with a separate hold for in-app (Apple) sales: Apple pays
     * FeatureMe about a month after the sale, and buyers ask Apple, not us, for refunds.
     */
    public List<PostPurchase> sharesDue(Instant soldBefore, Instant appleSoldBefore) {
        Criteria stripeSales = new Criteria().andOperator(
            Criteria.where("source").ne(PostPurchase.SOURCE_APPLE), Criteria.where("createdAt").lte(soldBefore));
        Criteria appleSales = new Criteria().andOperator(
            Criteria.where("source").is(PostPurchase.SOURCE_APPLE), Criteria.where("createdAt").lte(appleSoldBefore));
        return mongoTemplate.find(new Query(Criteria.where("status").is(PostPurchase.PAID)
            .and("shares").elemMatch(Criteria.where("transferId").is(null).and("cents").gt(0))
            .orOperator(stripeSales, appleSales)), PostPurchase.class);
    }

    /** Refunded sales where someone's part hasn't been taken back yet */
    public List<PostPurchase> sharesToTakeBack() {
        return mongoTemplate.find(new Query(Criteria.where("status").is(PostPurchase.REFUNDED)
            .and("shares").elemMatch(Criteria.where("transferId").ne(null).and("reversed").is(false))), PostPurchase.class);
    }

    public void markSharePaid(String purchaseId, String userId, String transferId) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(purchaseId).and("shares.userId").is(userId)),
            new Update().set("shares.$.transferId", transferId), PostPurchase.class);
    }

    public void markShareReversed(String purchaseId, String userId) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(purchaseId).and("shares.userId").is(userId)),
            new Update().set("shares.$.reversed", true), PostPurchase.class);
    }

    /**
     * Refunds remove access and take the sale off the post's count.
     *
     * @return the purchases this call changed (empty if they were already refunded)
     */
    public List<PostPurchase> markRefunded(String paymentIntentId, Instant now) {
        if (paymentIntentId == null) return List.of();
        List<String> from = List.of(PostPurchase.PAID, PostPurchase.DISPUTED);
        List<PostPurchase> changed = new java.util.ArrayList<>();
        for (PostPurchase p : mongoTemplate.find(new Query(Criteria.where("paymentIntentId").is(paymentIntentId)
                .and("status").in(from)), PostPurchase.class)) {
            // Conditional on the status, so a repeated refund event only counts once
            long modified = mongoTemplate.updateFirst(
                new Query(Criteria.where("_id").is(p.getId()).and("status").in(from)),
                new Update().set("status", PostPurchase.REFUNDED).set("updatedAt", now),
                PostPurchase.class).getModifiedCount();
            if (modified > 0) {
                changeSalesCount(p.getPostId(), -1);
                p.setStatus(PostPurchase.REFUNDED);
                changed.add(p);
            }
        }
        return changed;
    }

    private void changeSalesCount(String postId, int by) {
        if (postId == null) return;
        Query query = new Query(Criteria.where("_id").is(postId));
        if (by < 0) query.addCriteria(Criteria.where("salesCount").gt(0));
        mongoTemplate.updateFirst(query, new Update().inc("salesCount", by), Posts.class);
    }

    /** Paid leases of this post (not exclusives) paid for after this time */
    public List<PostPurchase> leasesPaidAfter(String postId, Instant time) {
        return mongoTemplate.find(new Query(Criteria.where("postId").is(postId)
            .and("status").is(PostPurchase.PAID)
            .and("tier").ne(LicenseTier.EXCLUSIVE.name())
            .and("createdAt").gt(time)), PostPurchase.class);
    }

    /** A chargeback removes access while it's open */
    public long markDisputed(String paymentIntentId, Instant now) {
        return setStatus(paymentIntentId, List.of(PostPurchase.PAID), PostPurchase.DISPUTED, now);
    }

    /** A dispute decided in FeatureMe's favor gives access back */
    public long markDisputeWon(String paymentIntentId, Instant now) {
        return setStatus(paymentIntentId, List.of(PostPurchase.DISPUTED), PostPurchase.PAID, now);
    }

    private long setStatus(String paymentIntentId, List<String> from, String to, Instant now) {
        if (paymentIntentId == null) return 0;
        return mongoTemplate.updateMulti(
            new Query(Criteria.where("paymentIntentId").is(paymentIntentId).and("status").in(from)),
            new Update().set("status", to).set("updatedAt", now),
            PostPurchase.class).getModifiedCount();
    }

    /** The buyer's paid purchases of this post (one per licence bought) */
    public List<PostPurchase> paidPurchases(String buyerId, String postId) {
        return mongoTemplate.find(new Query(Criteria.where("buyerId").is(buyerId).and("postId").is(postId)
            .and("status").is(PostPurchase.PAID)), PostPurchase.class);
    }

    /** The licences the buyer holds for this post */
    public Set<LicenseTier> ownedTiers(String buyerId, String postId) {
        Set<LicenseTier> tiers = EnumSet.noneOf(LicenseTier.class);
        for (PostPurchase p : paidPurchases(buyerId, postId)) {
            LicenseTier tier = LicenseTier.parse(p.getTier());
            if (tier != null) tiers.add(tier);
        }
        return tiers;
    }

    public Optional<PostPurchase> findById(String purchaseId) {
        return Optional.ofNullable(mongoTemplate.findById(purchaseId, PostPurchase.class));
    }

    /** What a buyer has bought, newest first (refunded ones are left out) */
    public List<PostPurchase> purchasesOf(String buyerId, int page, int size) {
        Query query = new Query(Criteria.where("buyerId").is(buyerId)
            .and("status").in(PostPurchase.PAID, PostPurchase.DISPUTED))
            .with(Sort.by(Sort.Direction.DESC, "createdAt"))
            .skip((long) page * size).limit(size);
        return mongoTemplate.find(query, PostPurchase.class);
    }

    /** Which of these posts the buyer owns */
    public List<String> ownedPostIds(String buyerId, List<String> postIds) {
        Query query = new Query(Criteria.where("buyerId").is(buyerId).and("postId").in(postIds)
            .and("status").is(PostPurchase.PAID));
        return mongoTemplate.findDistinct(query, "postId", PostPurchase.class, String.class);
    }

    private static Criteria earnedBy(String userId) {
        return new Criteria().orOperator(Criteria.where("sellerId").is(userId), Criteria.where("shares.userId").is(userId));
    }

    /** Sales a creator earns from (as author or featured artist), newest first, refunded ones included */
    public List<PostPurchase> recentSales(String sellerId, int page, int size) {
        return mongoTemplate.find(new Query(earnedBy(sellerId))
            .with(Sort.by(Sort.Direction.DESC, "createdAt")).skip((long) page * size).limit(size), PostPurchase.class);
    }

    /** Sales a creator earns from: count and their part, in cents */
    public record SalesSummary(long sales, long earnedCents) { }

    public SalesSummary salesOf(String sellerId) {
        List<PostPurchase> sales = mongoTemplate.find(new Query(earnedBy(sellerId)
            .and("status").is(PostPurchase.PAID)), PostPurchase.class);
        return new SalesSummary(sales.size(), sales.stream().mapToLong(p -> p.centsFor(sellerId)).sum());
    }

    private static long parseCents(String value) {
        if (value == null) return 0;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
