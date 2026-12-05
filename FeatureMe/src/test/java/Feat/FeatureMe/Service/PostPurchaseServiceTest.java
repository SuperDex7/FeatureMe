package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.bson.BsonString;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import com.mongodb.client.result.UpdateResult;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;

@DisplayName("Purchase records")
class PostPurchaseServiceTest {

    private MongoTemplate mongo;
    private NotificationService notifications;
    private PostPurchaseService purchases;

    private final Map<String, String> metadata = Map.ofEntries(
        Map.entry("kind", "post_purchase"), Map.entry("postId", "p1"), Map.entry("postTitle", "Night Drive"),
        Map.entry("tier", "PREMIUM"), Map.entry("buyerId", "b1"), Map.entry("buyerUserName", "buyer"),
        Map.entry("sellerId", "s1"), Map.entry("sellerUserName", "seller"), Map.entry("priceCents", "500"),
        Map.entry("sellerCents", "425"), Map.entry("mp3Key", "private/downloads/a.mp3"),
        Map.entry("wavKey", "private/downloads/a.wav"), Map.entry("termsVersion", "2026-12-02"));

    @BeforeEach
    void setUp() {
        mongo = mock(MongoTemplate.class);
        notifications = mock(NotificationService.class);
        purchases = new PostPurchaseService(mongo, notifications);
    }

    @Test
    @DisplayName("a paid checkout is recorded once, from the server's own metadata, and the creator is told")
    void recordsOnce() {
        when(mongo.upsert(any(Query.class), any(Update.class), eq(PostPurchase.class)))
            .thenReturn(UpdateResult.acknowledged(0, 0L, new BsonString("new")));
        assertThat(purchases.recordPaid("cs_1", "pi_1", metadata, "Jane Doe", true, Instant.EPOCH)).isTrue();

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).upsert(query.capture(), update.capture(), eq(PostPurchase.class));
        assertThat(query.getValue().getQueryObject().toJson()).contains("\"checkoutSessionId\": \"cs_1\"");
        org.bson.Document onInsert = (org.bson.Document) update.getValue().getUpdateObject().get("$setOnInsert");
        assertThat(onInsert).containsEntry("status", "PAID").containsEntry("priceCents", 500L)
            .containsEntry("sellerCents", 425L).containsEntry("paymentIntentId", "pi_1")
            .containsEntry("createdAt", Instant.EPOCH).containsEntry("tier", "PREMIUM")
            .containsEntry("wavKey", "private/downloads/a.wav").containsEntry("buyerName", "Jane Doe")
            .containsEntry("acceptedTermsVersion", "2026-12-02");
        // The licence wording is saved with the purchase, producer filled in
        Feat.FeatureMe.Entity.LicenseText license = (Feat.FeatureMe.Entity.LicenseText) onInsert.get("license");
        assertThat(license.getName()).isEqualTo("Premium lease");
        assertThat(license.getVersion()).isEqualTo(LicenseTier.TEMPLATE_VERSION);
        assertThat(license.getTerms()).contains("Up to 500,000 streams")
            .anyMatch(t -> t.contains("Prod. by seller"));
        assertThat(update.getValue().getUpdateObject().keySet()).containsExactly("$setOnInsert");
        verify(notifications).notify(eq("seller"), eq("p1"), eq("buyer"), contains("Premium lease"), any(), eq(PushService.Kind.SALES));
        // The sale is counted on the post
        ArgumentCaptor<Update> count = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(any(Query.class), count.capture(), eq(Posts.class));
        assertThat(count.getValue().getUpdateObject().toJson()).contains("\"$inc\": {\"salesCount\": 1}");
    }

    @Test
    @DisplayName("the same webhook again (or twice at once) changes nothing and notifies no one")
    void duplicates() {
        when(mongo.upsert(any(Query.class), any(Update.class), eq(PostPurchase.class)))
            .thenReturn(UpdateResult.acknowledged(1, 0L, null));
        assertThat(purchases.recordPaid("cs_1", "pi_1", metadata, "Jane Doe", false, Instant.EPOCH)).isFalse();

        when(mongo.upsert(any(Query.class), any(Update.class), eq(PostPurchase.class)))
            .thenThrow(new DuplicateKeyException("dup"));
        assertThat(purchases.recordPaid("cs_1", "pi_1", metadata, "Jane Doe", false, Instant.EPOCH)).isFalse();
        verify(notifications, never()).notify(anyString(), anyString(), anyString(), anyString(), any(), any());
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
    }

    @Test
    @DisplayName("disputes only move purchases between the right states")
    void statusChanges() {
        when(mongo.updateMulti(any(Query.class), any(Update.class), eq(PostPurchase.class)))
            .thenReturn(UpdateResult.acknowledged(1, 1L, null));
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);

        purchases.markDisputed("pi_1", Instant.EPOCH);
        purchases.markDisputeWon("pi_1", Instant.EPOCH);
        verify(mongo, org.mockito.Mockito.times(2)).updateMulti(query.capture(), any(Update.class), eq(PostPurchase.class));
        assertThat(query.getAllValues().get(0).getQueryObject().toJson()).contains("\"$in\": [\"PAID\"]");
        assertThat(query.getAllValues().get(1).getQueryObject().toJson()).contains("\"$in\": [\"DISPUTED\"]");
    }

    @Test
    @DisplayName("a refund removes access and the sale from the count, once")
    void refunds() {
        PostPurchase p = new PostPurchase();
        p.setId("pur_1");
        p.setPostId("p1");
        p.setStatus(PostPurchase.PAID);
        when(mongo.find(any(Query.class), eq(PostPurchase.class))).thenReturn(java.util.List.of(p));
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(PostPurchase.class)))
            .thenReturn(UpdateResult.acknowledged(1, 1L, null));
        assertThat(purchases.markRefunded("pi_1", Instant.EPOCH)).hasSize(1);
        ArgumentCaptor<Update> count = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(any(Query.class), count.capture(), eq(Posts.class));
        assertThat(count.getValue().getUpdateObject().toJson()).contains("\"$inc\": {\"salesCount\": -1}");

        // Already refunded by a repeated event: nothing changes
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(PostPurchase.class)))
            .thenReturn(UpdateResult.acknowledged(0, 0L, null));
        assertThat(purchases.markRefunded("pi_1", Instant.EPOCH)).isEmpty();
        assertThat(purchases.markRefunded(null, Instant.EPOCH)).isEmpty();
    }

    @Test
    @DisplayName("shares survive the trip through Stripe's metadata, odd names included")
    void shareMetadata() {
        Feat.FeatureMe.Entity.SaleShare share = new Feat.FeatureMe.Entity.SaleShare("u1", "a|b.c", "acct_9", 701);
        Feat.FeatureMe.Entity.SaleShare back = PostPurchaseService
            .sharesFrom(Map.of("share0", PostPurchaseService.shareMetadata(share))).get(0);
        assertThat(back.getUserId()).isEqualTo("u1");
        assertThat(back.getUserName()).isEqualTo("a|b.c");
        assertThat(back.getAccountId()).isEqualTo("acct_9");
        assertThat(back.getCents()).isEqualTo(701);
        assertThat(PostPurchaseService.sharesFrom(Map.of())).isNull();
    }

    @Test
    @DisplayName("each person's earnings are their own part")
    void centsFor() {
        PostPurchase p = new PostPurchase();
        p.setSellerId("s1");
        p.setSellerCents(1424);
        p.setShares(List.of(new Feat.FeatureMe.Entity.SaleShare("s1", "seller", "acct_1", 1424),
            new Feat.FeatureMe.Entity.SaleShare("a1", "artist", "acct_2", 701)));
        assertThat(p.centsFor("s1")).isEqualTo(1424);
        assertThat(p.centsFor("a1")).isEqualTo(701);
        assertThat(p.centsFor("other")).isZero();
    }
}
