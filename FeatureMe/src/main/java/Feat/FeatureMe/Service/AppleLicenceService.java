package Feat.FeatureMe.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.apple.itunes.storekit.model.Environment;
import com.apple.itunes.storekit.model.JWSTransactionDecodedPayload;
import com.apple.itunes.storekit.model.NotificationTypeV2;

import Feat.FeatureMe.Entity.AppleLicenceOffer;
import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.User;

/**
 * Buying licences in the iPhone app with Apple in-app purchase.
 *
 * Apple only sells products at fixed prices, so each licence is sold as the
 * cheapest consumable product (com.featureme.app.licence.<cents>) whose price,
 * after Apple's commission, still covers the creator's share and FeatureMe's
 * cut. Creators get exactly what they get on the website.
 *
 *   1. offer:    the app asks to buy; the same checks as the website's checkout run,
 *                and the sale is kept under a new id (the purchase's appAccountToken).
 *   2. the app buys the product from Apple with that token.
 *   3. complete: the app sends Apple's signed transaction; it's verified and
 *                matched to the offer, and the licence is recorded.
 *
 * Refunds come from Apple's server notifications. Exclusives aren't sold in
 * the app: two people paying for one at the same moment needs a refund, and
 * only Apple can give those.
 */
@Service
public class AppleLicenceService {

    /** US prices (cents) of the licence products to create in App Store Connect */
    static final List<Long> DEFAULT_PRODUCT_PRICES = List.of(
        399L, 499L, 599L, 699L, 799L, 899L, 999L, 1199L, 1299L, 1499L, 1699L, 1999L, 2299L, 2499L, 2999L, 3499L,
        3999L, 4499L, 4999L, 5999L, 6999L, 7999L, 8999L, 9999L, 11999L, 12999L, 14999L, 17999L, 19999L, 24999L,
        29999L, 34999L, 39999L, 49999L, 59999L, 74999L, 99999L);

    /** Long enough for Ask to Buy approvals and purchases finished after the app was closed */
    static final Duration OFFER_LIFETIME = Duration.ofDays(30);

    private final SellingService selling;
    private final AppleSubscriptionService verifier;
    private final MongoTemplate mongoTemplate;
    private final boolean enabled;
    private final int commissionPercent;
    private final List<Long> productPrices;
    private final boolean paySandboxSales;

    public AppleLicenceService(SellingService selling, AppleSubscriptionService apple, MongoTemplate mongoTemplate,
            @Value("${payments.apple.licences-enabled:false}") boolean enabled,
            // 15 with Apple's Small Business Program (under $1M a year), otherwise 30
            @Value("${payments.apple.commission-percent:15}") int commissionPercent,
            @Value("${payments.apple.licence-prices:}") String productPrices,
            @Value("${payments.apple.pay-sandbox-sales:false}") boolean paySandboxSales) {
        if (commissionPercent < 0 || commissionPercent >= 100) {
            throw new IllegalArgumentException("payments.apple.commission-percent must be 0-99");
        }
        this.selling = selling;
        this.verifier = apple;
        this.mongoTemplate = mongoTemplate;
        this.enabled = enabled;
        this.commissionPercent = commissionPercent;
        this.productPrices = productPrices == null || productPrices.isBlank() ? DEFAULT_PRODUCT_PRICES
            : Arrays.stream(productPrices.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .map(Long::parseLong).sorted().toList();
        this.paySandboxSales = paySandboxSales;
        if (apple != null) apple.setLicenceNotifications(this::handleNotification);
    }

    public static String productId(long cents) {
        return AppleSubscriptionService.LICENCE_PRODUCT_PREFIX + cents;
    }

    /** The smallest Apple price that, after Apple's commission, still leaves the full licence price */
    long minimumStorePrice(long priceCents) {
        return BigDecimal.valueOf(priceCents).multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(100 - commissionPercent), 0, RoundingMode.CEILING).longValueExact();
    }

    /** The product a licence at this price is sold as, if one is high enough */
    Optional<Long> storePriceFor(long priceCents) {
        long minimum = minimumStorePrice(priceCents);
        return productPrices.stream().filter(p -> p >= minimum).findFirst();
    }

    public record AppleTier(String tier, String productId, long storePriceCents) { }

    /** Which of a post's licences can be bought in the app, and as which product */
    public List<AppleTier> appleTiers(String postId, User viewer) {
        List<AppleTier> tiers = new ArrayList<>();
        if (!enabled) return tiers;
        SellingService.ListingView listing = selling.listing(postId, viewer);
        for (SellingService.TierOffer offer : listing.tiers()) {
            LicenseTier tier = LicenseTier.parse(offer.tier());
            if (tier == null || tier.exclusive()) continue;
            storePriceFor(offer.priceCents())
                .ifPresent(store -> tiers.add(new AppleTier(offer.tier(), productId(store), store)));
        }
        return tiers;
    }

    public record Offer(String appAccountToken, String productId, long storePriceCents) { }

    /** Step 1: checks the buyer can buy this licence now and keeps the sale for when Apple confirms it */
    public Offer offer(String postId, String tierName, User buyer) {
        if (!enabled) {
            throw new SaleException(HttpStatus.CONFLICT, "Licences can't be bought in the app right now.");
        }
        LicenseTier tier = LicenseTier.parse(tierName);
        if (tier == null) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Pick a licence.");
        }
        if (tier.exclusive()) {
            throw new SaleException(HttpStatus.CONFLICT, "The exclusive can't be bought in the app.");
        }
        SellingService.PreparedSale sale = selling.prepareSale(postId, tier.name(), buyer);
        long price = sale.quote().priceCents();
        long store = storePriceFor(price).orElseThrow(() ->
            new SaleException(HttpStatus.CONFLICT, "This licence costs more than the app can charge."));

        Map<String, String> metadata = new LinkedHashMap<>(sale.metadata());
        metadata.put("source", PostPurchase.SOURCE_APPLE);
        metadata.put("appleProductId", productId(store));
        // Recorded as price + "fee" = what the buyer paid Apple, like the website's service fee
        metadata.put("serviceFeeCents", Long.toString(store - price));
        metadata.remove("termsVersion");

        String token = UUID.randomUUID().toString();
        Instant now = Instant.now();
        mongoTemplate.save(new AppleLicenceOffer(token, buyer.getId(), sale.post().getId(), tier.name(),
            productId(store), store, metadata, now, now.plus(OFFER_LIFETIME)));
        return new Offer(token, productId(store), store);
    }

    public record Completed(String purchaseId, String postId, String tier) { }

    /** Step 3: verifies Apple's signed transaction and records the licence. Safe to send more than once. */
    public Completed complete(String signedTransaction, User buyer) throws AppleSubscriptionService.RetryLaterException {
        JWSTransactionDecodedPayload tx = verifier.verifyTransaction(signedTransaction);
        if (tx == null || !AppleSubscriptionService.isLicenceProduct(tx.getProductId())) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "This purchase couldn't be checked with Apple.");
        }
        PostPurchase existing = byTransaction(tx.getTransactionId());
        if (existing != null) {
            if (!existing.getBuyerId().equals(buyer.getId())) {
                throw new SaleException(HttpStatus.FORBIDDEN, "This purchase belongs to another FeatureMe account.");
            }
            return new Completed(existing.getId(), existing.getPostId(), existing.getTier());
        }
        if (tx.getRevocationDate() != null) {
            throw new SaleException(HttpStatus.CONFLICT, "Apple refunded this purchase.");
        }
        AppleLicenceOffer offer = tx.getAppAccountToken() == null ? null
            : mongoTemplate.findById(tx.getAppAccountToken().toString(), AppleLicenceOffer.class);
        if (offer == null) {
            System.err.println("Apple licence: no offer for transaction " + tx.getTransactionId() + " ("
                + tx.getProductId() + ", token " + tx.getAppAccountToken() + "). MATCH BY HAND or the buyer asks Apple for a refund.");
            throw new SaleException(HttpStatus.CONFLICT,
                "We couldn't match this purchase to a licence. Contact FeatureMe support and we'll sort it out.");
        }
        if (!offer.getBuyerId().equals(buyer.getId())) {
            throw new SaleException(HttpStatus.FORBIDDEN, "This purchase belongs to another FeatureMe account.");
        }
        if (!offer.getProductId().equals(tx.getProductId())) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "This purchase doesn't match the licence.");
        }

        Map<String, String> metadata = new LinkedHashMap<>(offer.getMetadata());
        metadata.put("appleTransactionId", tx.getTransactionId());
        boolean sandbox = tx.getEnvironment() != Environment.PRODUCTION;
        if (sandbox && !paySandboxSales) {
            // TestFlight and App Review purchases are free: give the licence, pay nobody
            metadata.keySet().removeIf(k -> k.startsWith("share"));
            metadata.put("sellerCents", "0");
            metadata.put("platformCutCents", "0");
        }
        Instant paidAt = tx.getPurchaseDate() != null ? Instant.ofEpochMilli(tx.getPurchaseDate()) : Instant.now();
        selling.recordAppleSale(tx.getTransactionId(), metadata, buyer.getUserName(), paidAt);
        PostPurchase recorded = byTransaction(tx.getTransactionId());
        if (recorded == null) {
            throw new SaleException(HttpStatus.INTERNAL_SERVER_ERROR, "Couldn't save your licence. Try again.");
        }
        return new Completed(recorded.getId(), recorded.getPostId(), recorded.getTier());
    }

    /** Apple refunded (or revoked) a licence purchase: access goes and creators' payouts are taken back */
    AppleSubscriptionService.Result handleNotification(NotificationTypeV2 type, JWSTransactionDecodedPayload tx) {
        if (type != NotificationTypeV2.REFUND && type != NotificationTypeV2.REVOKE) {
            return new AppleSubscriptionService.Result(AppleSubscriptionService.Outcome.IGNORED,
                "No change for licence purchase " + type);
        }
        int changed = selling.recordRefund(PostPurchase.APPLE_ID_PREFIX + tx.getTransactionId());
        return new AppleSubscriptionService.Result(changed > 0 ? AppleSubscriptionService.Outcome.APPLIED
            : AppleSubscriptionService.Outcome.IGNORED, "Licence purchase " + tx.getTransactionId() + " " + type);
    }

    private PostPurchase byTransaction(String transactionId) {
        return mongoTemplate.findOne(new Query(Criteria.where("appleTransactionId").is(transactionId)),
            PostPurchase.class);
    }
}
