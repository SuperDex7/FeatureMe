package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import Feat.FeatureMe.Entity.AppleLicenceOffer;
import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;

@DisplayName("Licences bought in the iPhone app")
class AppleLicenceServiceTest {

    private static final String BUNDLE = "com.featureme.app";
    private static final long APP_ID = 6754936268L;
    private static AppleSubscriptionServiceTest.Chain apple;

    private MongoTemplate mongo;
    private SellingService selling;
    private AppleSubscriptionService verifier;
    private AppleLicenceService service;
    private User buyer;

    @BeforeEach
    void setUp() throws Exception {
        if (apple == null) apple = new AppleSubscriptionServiceTest.Chain();
        mongo = mock(MongoTemplate.class);
        selling = mock(SellingService.class);
        verifier = new AppleSubscriptionService(mock(MongoTemplate.class), mock(SubscriptionAccess.class), apple.root,
            BUNDLE, APP_ID, false);
        service = new AppleLicenceService(selling, verifier, mongo, true, 15, "", false);
        buyer = new User();
        buyer.setId("buyer-1");
        buyer.setUserName("fan");
    }

    private static String transaction(String productId, UUID token, String environment, Long revoked) {
        Map<String, Object> tx = new HashMap<>();
        tx.put("transactionId", "2000");
        tx.put("originalTransactionId", "2000");
        tx.put("bundleId", BUNDLE);
        tx.put("productId", productId);
        tx.put("type", "Consumable");
        tx.put("environment", environment);
        tx.put("purchaseDate", System.currentTimeMillis());
        tx.put("signedDate", System.currentTimeMillis());
        if (token != null) tx.put("appAccountToken", token.toString());
        if (revoked != null) tx.put("revocationDate", revoked);
        return apple.sign(tx);
    }

    private AppleLicenceOffer offerFor(UUID token, String buyerId) {
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("postId", "post-1");
        metadata.put("tier", "BASIC");
        metadata.put("buyerId", buyerId);
        metadata.put("sellerCents", "1700");
        metadata.put("platformCutCents", "300");
        metadata.put("share0", "seller-1|acct_1|1700|maya");
        return new AppleLicenceOffer(token.toString(), buyerId, "post-1", "BASIC", "com.featureme.app.licence.2499",
            2499, metadata, Instant.now(), Instant.now().plusSeconds(3600));
    }

    private PostPurchase recorded() {
        PostPurchase p = new PostPurchase();
        p.setId("purchase-1");
        p.setPostId("post-1");
        p.setTier("BASIC");
        p.setBuyerId("buyer-1");
        return p;
    }

    @Test
    @DisplayName("each licence uses the cheapest product that still leaves the creator and FeatureMe their full share")
    void pricing() {
        assertThat(service.minimumStorePrice(2000)).isEqualTo(2353);
        assertThat(service.storePriceFor(2000)).contains(2499L);
        assertThat(service.storePriceFor(300)).contains(399L);
        assertThat(service.storePriceFor(500000)).isEmpty();
        AppleLicenceService full = new AppleLicenceService(selling, null, mongo, true, 30, "999,2999", false);
        assertThat(full.storePriceFor(2000)).contains(2999L);
    }

    @Test
    @DisplayName("exclusives can't be bought in the app")
    void noExclusives() {
        assertThatThrownBy(() -> service.offer("post-1", "EXCLUSIVE", buyer)).isInstanceOf(SaleException.class);
        verify(selling, never()).prepareSale(anyString(), anyString(), any());
    }

    @Test
    @DisplayName("an offer runs the website's checks and keeps the sale under the purchase's token")
    @SuppressWarnings("unchecked")
    void offer() {
        Posts post = new Posts();
        post.setId("post-1");
        Map<String, String> metadata = new LinkedHashMap<>(Map.of("postId", "post-1", "serviceFeeCents", "124"));
        when(selling.prepareSale("post-1", "BASIC", buyer)).thenReturn(new SellingService.PreparedSale(
            post, LicenseTier.BASIC, new SalePricing(15, 300, 500000, new java.math.BigDecimal("4.4"), 30).quote(2000),
            null, metadata));
        AppleLicenceService.Offer offer = service.offer("post-1", "BASIC", buyer);
        assertThat(offer.productId()).isEqualTo("com.featureme.app.licence.2499");
        ArgumentCaptor<AppleLicenceOffer> saved = ArgumentCaptor.forClass(AppleLicenceOffer.class);
        verify(mongo).save(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(offer.appAccountToken());
        assertThat(saved.getValue().getMetadata()).containsEntry("source", "APPLE").containsEntry("serviceFeeCents", "499");
    }

    @Test
    @DisplayName("a verified purchase matching its offer records the licence")
    @SuppressWarnings("unchecked")
    void complete() throws Exception {
        UUID token = UUID.randomUUID();
        when(mongo.findById(token.toString(), AppleLicenceOffer.class)).thenReturn(offerFor(token, "buyer-1"));
        when(mongo.findOne(any(Query.class), eq(PostPurchase.class))).thenReturn(null, recorded());
        AppleLicenceService.Completed done = service.complete(
            transaction("com.featureme.app.licence.2499", token, "Production", null), buyer);
        assertThat(done.purchaseId()).isEqualTo("purchase-1");
        ArgumentCaptor<Map<String, String>> metadata = ArgumentCaptor.forClass(Map.class);
        verify(selling).recordAppleSale(eq("2000"), metadata.capture(), eq("fan"), any());
        assertThat(metadata.getValue()).containsEntry("appleTransactionId", "2000").containsKey("share0");
    }

    @Test
    @DisplayName("TestFlight and App Review purchases give the licence but pay nobody")
    @SuppressWarnings("unchecked")
    void sandboxPaysNobody() throws Exception {
        UUID token = UUID.randomUUID();
        when(mongo.findById(token.toString(), AppleLicenceOffer.class)).thenReturn(offerFor(token, "buyer-1"));
        when(mongo.findOne(any(Query.class), eq(PostPurchase.class))).thenReturn(null, recorded());
        service.complete(transaction("com.featureme.app.licence.2499", token, "Sandbox", null), buyer);
        ArgumentCaptor<Map<String, String>> metadata = ArgumentCaptor.forClass(Map.class);
        verify(selling).recordAppleSale(eq("2000"), metadata.capture(), eq("fan"), any());
        assertThat(metadata.getValue()).doesNotContainKey("share0").containsEntry("sellerCents", "0");
    }

    @Test
    @DisplayName("someone else's purchase, a different product, a refunded one or a forged one is refused")
    void refusals() {
        UUID token = UUID.randomUUID();
        when(mongo.findById(token.toString(), AppleLicenceOffer.class)).thenReturn(offerFor(token, "someone-else"));
        assertThatThrownBy(() -> service.complete(
            transaction("com.featureme.app.licence.2499", token, "Production", null), buyer))
            .isInstanceOf(SaleException.class).hasMessageContaining("another FeatureMe account");

        UUID mine = UUID.randomUUID();
        when(mongo.findById(mine.toString(), AppleLicenceOffer.class)).thenReturn(offerFor(mine, "buyer-1"));
        assertThatThrownBy(() -> service.complete(
            transaction("com.featureme.app.licence.399", mine, "Production", null), buyer))
            .isInstanceOf(SaleException.class).hasMessageContaining("doesn't match");
        assertThatThrownBy(() -> service.complete(
            transaction("com.featureme.app.licence.2499", mine, "Production", System.currentTimeMillis()), buyer))
            .isInstanceOf(SaleException.class).hasMessageContaining("refunded");
        assertThatThrownBy(() -> service.complete("not.a.jws", buyer)).isInstanceOf(SaleException.class);
        assertThatThrownBy(() -> service.complete(
            transaction("com.featureme.app.plus.monthly", mine, "Production", null), buyer))
            .isInstanceOf(SaleException.class);
        verify(selling, never()).recordAppleSale(anyString(), any(), anyString(), any());
    }

    @Test
    @DisplayName("Apple's refund notification takes the licence away and the creators' payouts back")
    void refund() throws Exception {
        when(selling.recordRefund("apple:2000")).thenReturn(1);
        Map<String, Object> data = new HashMap<>();
        data.put("bundleId", BUNDLE);
        data.put("appAppleId", APP_ID);
        data.put("environment", "Production");
        data.put("signedTransactionInfo", transaction("com.featureme.app.licence.2499", UUID.randomUUID(), "Production", 1L));
        Map<String, Object> payload = new HashMap<>();
        payload.put("notificationType", "REFUND");
        payload.put("notificationUUID", "uuid-2");
        payload.put("version", "2.0");
        payload.put("signedDate", System.currentTimeMillis());
        payload.put("data", data);
        AppleSubscriptionService.Result result = verifier.handleNotification(
            "{\"signedPayload\":\"" + apple.sign(payload) + "\"}", System.currentTimeMillis());
        assertThat(result.outcome()).isEqualTo(AppleSubscriptionService.Outcome.APPLIED);
        verify(selling).recordRefund("apple:2000");
    }

    @Test
    @DisplayName("only licences the creator's price fits are offered in the app, never the exclusive")
    void appleTiers() {
        when(selling.listing("post-1", null)).thenReturn(new SellingService.ListingView("FOR_SALE", 0, null, false,
            List.of(new SellingService.TierOffer("BASIC", "Basic", 2000, 124, 2124, 1700, List.of(), List.of()),
                new SellingService.TierOffer("EXCLUSIVE", "Exclusive", 50000, 0, 0, 0, List.of(), List.of())),
            "usd", List.of()));
        assertThat(service.appleTiers("post-1", null))
            .containsExactly(new AppleLicenceService.AppleTier("BASIC", "com.featureme.app.licence.2499", 2499));
    }
}
