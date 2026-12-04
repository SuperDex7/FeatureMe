package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import com.mongodb.client.result.UpdateResult;
import com.stripe.exception.StripeException;

import Feat.FeatureMe.Entity.OpenCheckout;
import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.SaleListing;
import Feat.FeatureMe.Entity.SaleShare;
import Feat.FeatureMe.Entity.SaleSplit;
import Feat.FeatureMe.Entity.SellerTermsAcceptance;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.PostsRepository;

@DisplayName("Selling licences for posts")
class SellingServiceTest {

    private MongoTemplate mongo;
    private PostsRepository postsRepository;
    private StripeConnectGateway stripe;
    private PostPurchaseService purchases;
    private S3Service s3;
    private AudioProcessor audio;
    private NotificationService notifications;
    private SellingService selling;

    private User seller;
    private User buyer;
    private Posts post;
    private final List<String> uploadedKeys = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        mongo = mock(MongoTemplate.class);
        postsRepository = mock(PostsRepository.class);
        stripe = mock(StripeConnectGateway.class);
        purchases = mock(PostPurchaseService.class);
        s3 = mock(S3Service.class);
        audio = mock(AudioProcessor.class);
        notifications = mock(NotificationService.class);
        SalePricing pricing = new SalePricing(15, 300, 500000, new BigDecimal("4.4"), 30);
        selling = new SellingService(mongo, postsRepository, stripe, pricing, purchases, s3, audio, notifications,
            "https://featureme.test/", false, 7);

        seller = user("s1", "seller");
        seller.setStripeConnectAccountId("acct_1");
        seller.setSellerReady(true);
        buyer = user("b1", "buyer");

        post = new Posts();
        post.setId("p1");
        post.setTitle("Night Drive");
        post.setAuthor(seller);
        post.setStatus("PUBLISHED");
        post.setSale(listing(Map.of("BASIC", 2500L, "PREMIUM", 5000L, "EXCLUSIVE", 50000L), true, false));
        when(postsRepository.findById("p1")).thenReturn(Optional.of(post));
        when(purchases.ownedTiers(anyString(), anyString())).thenReturn(EnumSet.noneOf(LicenseTier.class));
        when(purchases.paidPurchases(anyString(), anyString())).thenReturn(List.of());
        when(purchases.salesOf(anyString())).thenReturn(new PostPurchaseService.SalesSummary(0, 0));
        when(stripe.createPostCheckout(any(), anyString(), anyString(), anyString(), any(), any(),
            anyString(), anyString(), any())).thenReturn(new StripeConnectGateway.Checkout("cs_1", "https://checkout.stripe.test/cs_1"));
        when(s3.privateDownloadUrl(anyString(), any(), any())).thenAnswer(i -> "https://signed/" + i.getArgument(0));
        org.mockito.Mockito.doAnswer(i -> { uploadedKeys.add(i.getArgument(0)); return null; })
            .when(s3).uploadPrivateFile(anyString(), any(), anyLong());
        when(audio.probe(any())).thenReturn(new AudioProcessor.AudioInfo("pcm_s16le", 180));
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Posts.class))).thenReturn(updated(1));
        when(mongo.exists(any(Query.class), eq(SellerTermsAcceptance.class))).thenReturn(true);
    }

    private static UpdateResult updated(long n) {
        return UpdateResult.acknowledged(n, n, null);
    }

    private static SaleListing listing(Map<String, Long> prices, boolean wav, boolean stems) {
        SaleListing l = new SaleListing();
        l.setPrices(new LinkedHashMap<>(prices));
        l.setMp3Key("private/downloads/a.mp3");
        l.setMp3FileName("Night Drive.mp3");
        if (wav) {
            l.setWavKey("private/downloads/a.wav");
            l.setWavFileName("Night Drive.wav");
        }
        if (stems) {
            l.setStemsKey("private/downloads/a.zip");
            l.setStemsFileName("Night Drive (stems).zip");
        }
        return l;
    }

    private static User user(String id, String name) {
        User u = new User();
        u.setId(id);
        u.setUserName(name);
        u.setEmail(name + "@example.com");
        return u;
    }

    private static MockMultipartFile wav() {
        return new MockMultipartFile("file", "master.wav", "audio/wav", new byte[] { 1, 2, 3 });
    }

    private static MockMultipartFile mp3() {
        return new MockMultipartFile("file", "beat.mp3", "audio/mpeg", new byte[] { 1, 2, 3 });
    }

    private static MockMultipartFile zip() {
        return new MockMultipartFile("stems", "stems.zip", "application/zip", new byte[] { 'P', 'K', 3, 4, 0 });
    }

    private static SellingService.ListingRequest prices(Object... tierAndDollars) {
        Map<String, Double> map = new LinkedHashMap<>();
        for (int i = 0; i < tierAndDollars.length; i += 2) {
            map.put((String) tierAndDollars[i], ((Number) tierAndDollars[i + 1]).doubleValue());
        }
        return new SellingService.ListingRequest(map, "FULL", null);
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((SaleException) e).status();
    }

    private Posts newPost() {
        Posts p = new Posts();
        p.setTitle("Night Drive");
        return p;
    }

    // ---- listing ----

    @Test
    @DisplayName("one WAV upload makes the buyers' MP3 and the preview, and every paid file is private")
    void listingFromWav() throws Exception {
        Posts p = newPost();
        p.setFreeDownload(true);
        SellingService.PreparedListing prepared = selling.prepareListing(p,
            prices("BASIC", 25, "PREMIUM", 50, "STEMS", 100, "EXCLUSIVE", 500), wav(), zip(), seller);

        SaleListing l = p.getSale();
        assertThat(l.getPrices()).containsExactly(Map.entry("BASIC", 2500L), Map.entry("PREMIUM", 5000L),
            Map.entry("STEMS", 10000L), Map.entry("EXCLUSIVE", 50000L));
        assertThat(uploadedKeys).hasSize(3).allMatch(k -> k.startsWith(S3Service.PRIVATE_PREFIX));
        assertThat(l.getMp3Key()).endsWith(".mp3");
        assertThat(l.getWavKey()).endsWith(".wav");
        assertThat(l.getStemsKey()).endsWith(".zip");
        assertThat(l.getMp3FileName()).isEqualTo("Night Drive.mp3");
        assertThat(p.getPrice()).isEqualTo(25.0);
        assertThat(p.isFreeDownload()).isFalse();
        assertThat(p.saleStatus()).isEqualTo("FOR_SALE");
        // 320k MP3 for buyers, 128k full-length preview for everyone
        verify(audio).toMp3(any(), any(), eq(SellingService.MP3_KBPS), eq(0));
        verify(audio).toMp3(any(), eq(prepared.preview()), eq(SellingService.PREVIEW_KBPS), eq(0));
        prepared.preview().toFile().delete();
    }

    @Test
    @DisplayName("the preview can be a 60-second clip")
    void clipPreview() throws Exception {
        Posts p = newPost();
        SellingService.ListingRequest request = new SellingService.ListingRequest(Map.of("BASIC", 25.0), "CLIP", null);
        Path preview = selling.prepareListing(p, request, wav(), null, seller).preview();
        verify(audio).toMp3(any(), eq(preview), eq(SellingService.PREVIEW_KBPS), eq(AudioProcessor.CLIP_SECONDS));
        assertThat(p.getSale().getPreviewMode()).isEqualTo(SaleListing.PREVIEW_CLIP);
        preview.toFile().delete();
    }

    @Test
    @DisplayName("an MP3 upload can sell the Basic lease and exclusive, and is delivered as uploaded")
    void listingFromMp3() throws Exception {
        when(audio.probe(any())).thenReturn(new AudioProcessor.AudioInfo("mp3", 180));
        Posts p = newPost();
        Path preview = selling.prepareListing(p, prices("BASIC", 25, "EXCLUSIVE", 300), mp3(), null, seller).preview();
        assertThat(uploadedKeys).hasSize(1);
        assertThat(p.getSale().getWavKey()).isNull();
        verify(audio, never()).toMp3(any(), any(), eq(SellingService.MP3_KBPS), anyInt());
        preview.toFile().delete();

        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("PREMIUM", 50), mp3(), null, seller))
            .isInstanceOf(SaleException.class).hasMessageContaining("upload the song as a WAV");
    }

    private static int anyInt() {
        return org.mockito.ArgumentMatchers.anyInt();
    }

    @Test
    @DisplayName("listings need a licence, valid prices, payouts set up and the right files")
    void listingChecks() throws Exception {
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices(), wav(), null, seller))
            .hasMessageContaining("at least one licence");
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("BASIC", 2), wav(), null, seller))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
            .hasMessageContaining("Basic lease");
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("STEMS", 100), wav(), null, seller))
            .hasMessageContaining("stems ZIP");
        MockMultipartFile fakeZip = new MockMultipartFile("stems", "stems.zip", "application/zip", new byte[] { 1, 2, 3, 4 });
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("STEMS", 100), wav(), fakeZip, seller))
            .hasMessageContaining("isn't a valid ZIP");
        MockMultipartFile flac = new MockMultipartFile("file", "a.flac", "audio/flac", new byte[] { 1 });
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("BASIC", 25), flac, null, seller))
            .hasMessageContaining("WAV or MP3");
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("BASIC", 25), null, null, seller))
            .hasMessageContaining("Add the song");

        User noPayouts = user("x", "x");
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("BASIC", 25), wav(), null, noPayouts))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        verify(s3, never()).uploadPrivateFile(anyString(), any(), anyLong());
    }

    @Test
    @DisplayName("files that aren't real audio, or a missing ffmpeg, are reported plainly")
    void badAudio() throws Exception {
        when(audio.probe(any())).thenReturn(new AudioProcessor.AudioInfo("mp3", 180));
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("BASIC", 25), wav(), null, seller))
            .hasMessageContaining("isn't standard uncompressed audio");
        when(audio.probe(any())).thenThrow(new AudioProcessor.AudioException("That file doesn't look like audio."));
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("BASIC", 25), wav(), null, seller))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
            .hasMessage("That file doesn't look like audio.");
        verify(s3, never()).uploadPrivateFile(anyString(), any(), anyLong());
    }

    @Test
    @DisplayName("the client's post JSON can't set the listing, price or sales count")
    void clientCantSetSaleFields() throws Exception {
        String json = "{\"title\":\"x\",\"price\":5,\"salesCount\":90,"
            + "\"sale\":{\"prices\":{\"BASIC\":1},\"mp3Key\":\"private/downloads/someone-elses.mp3\"}}";
        Posts parsed;
        try {
            parsed = new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, Posts.class);
        } catch (com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException e) {
            return; // rejected outright is fine too
        }
        assertThat(parsed.getSale()).isNull();
        assertThat(parsed.getSalesCount()).isZero();
        assertThat(parsed.isForSale()).isFalse();
    }

    // ---- what's on sale ----

    @Test
    @DisplayName("the listing shows each licence's price, fee, files and terms")
    void listingView() {
        post.setSalesCount(12);
        SellingService.ListingView view = selling.listing("p1", null);
        assertThat(view.saleStatus()).isEqualTo("FOR_SALE");
        assertThat(view.salesCount()).isEqualTo(12);
        assertThat(view.tiers()).extracting(SellingService.TierOffer::tier).containsExactly("BASIC", "PREMIUM", "EXCLUSIVE");
        SellingService.TierOffer basic = view.tiers().get(0);
        assertThat(basic.priceCents()).isEqualTo(2500);
        assertThat(basic.totalCents()).isGreaterThan(2500);
        assertThat(basic.files()).containsExactly("MP3");
        // No stems uploaded, so the exclusive delivers MP3 + WAV
        assertThat(view.tiers().get(2).files()).containsExactly("MP3", "WAV");
        // The whole licence wording, not just the tier's own lines
        assertThat(basic.terms()).isEqualTo(LicenseTier.BASIC.text("seller").getTerms());
    }

    @Test
    @DisplayName("after an exclusive sale the post is off sale and shows as sold")
    void soldExclusively() {
        post.getSale().setExclusiveBuyerId("someone");
        SellingService.ListingView view = selling.listing("p1", null);
        assertThat(view.saleStatus()).isEqualTo("SOLD_EXCLUSIVE");
        assertThat(view.tiers()).isEmpty();
        assertThatThrownBy(() -> selling.checkout("p1", "BASIC", buyer)).hasMessageContaining("sold exclusively");
    }

    // ---- checkout ----

    @Test
    @DisplayName("checkout charges the licence + service fee and records which files it delivers")
    @SuppressWarnings("unchecked")
    void checkoutLease() throws StripeException {
        String url = selling.checkout("p1", "premium", buyer);
        assertThat(url).isEqualTo("https://checkout.stripe.test/cs_1");

        ArgumentCaptor<SalePricing.Quote> quote = ArgumentCaptor.forClass(SalePricing.Quote.class);
        ArgumentCaptor<Map<String, String>> metadata = ArgumentCaptor.forClass(Map.class);
        verify(stripe).createPostCheckout(quote.capture(), eq("Night Drive"), eq("Premium lease"),
            eq("seller"), eq("buyer@example.com"), metadata.capture(),
            eq("https://featureme.test/post/p1?purchase=success&tier=PREMIUM"), anyString(), isNull());
        assertThat(quote.getValue().priceCents()).isEqualTo(5000);
        assertThat(quote.getValue().sellerCents()).isEqualTo(4250);
        assertThat(metadata.getValue()).containsEntry("tier", "PREMIUM")
            .containsEntry("mp3Key", "private/downloads/a.mp3")
            .containsEntry("wavKey", "private/downloads/a.wav")
            .doesNotContainKey("stemsKey")
            .containsEntry("buyerId", "b1").containsEntry("sellerAccountId", "acct_1");
        // Leases don't hold anything
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
    }

    @Test
    @DisplayName("can't buy your own post, a licence that isn't on sale, or one you already have (or beat)")
    void checkoutRefusals() {
        assertThatThrownBy(() -> selling.checkout("p1", "BASIC", seller)).hasMessageContaining("your own post");
        assertThatThrownBy(() -> selling.checkout("p1", "STEMS", buyer)).hasMessageContaining("isn't on sale");
        assertThatThrownBy(() -> selling.checkout("p1", "NOPE", buyer))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        when(purchases.ownedTiers("b1", "p1")).thenReturn(EnumSet.of(LicenseTier.PREMIUM));
        assertThatThrownBy(() -> selling.checkout("p1", "PREMIUM", buyer)).hasMessageContaining("already own this licence");
        assertThatThrownBy(() -> selling.checkout("p1", "BASIC", buyer)).hasMessageContaining("bigger licence");
        // Upgrading is fine
        assertThat(selling.checkout("p1", "EXCLUSIVE", buyer)).isNotNull();

        seller.setSellerReady(false);
        assertThatThrownBy(() -> selling.checkout("p1", "BASIC", user("c", "c"))).hasMessageContaining("can't take payments");
    }

    @Test
    @DisplayName("checking out the exclusive holds it, so a second buyer is turned away")
    void exclusiveHold() throws StripeException {
        assertThat(selling.checkout("p1", "EXCLUSIVE", buyer)).isNotNull();
        ArgumentCaptor<Update> updates = ArgumentCaptor.forClass(Update.class);
        verify(mongo, org.mockito.Mockito.times(2)).updateFirst(any(Query.class), updates.capture(), eq(Posts.class));
        Document hold = (Document) updates.getAllValues().get(0).getUpdateObject().get("$set");
        assertThat(hold).containsEntry("sale.exclusiveHoldBuyerId", "b1");
        Document session = (Document) updates.getAllValues().get(1).getUpdateObject().get("$set");
        assertThat(session).containsEntry("sale.exclusiveHoldSessionId", "cs_1");

        // Someone else holds it: the atomic update matches nothing
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Posts.class))).thenReturn(updated(0));
        org.mockito.Mockito.clearInvocations(stripe);
        assertThatThrownBy(() -> selling.checkout("p1", "EXCLUSIVE", user("b2", "other")))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT))
            .hasMessageContaining("checking out the exclusive");
        verify(stripe, never()).createPostCheckout(any(), anyString(), anyString(), anyString(), any(),
            any(), anyString(), anyString(), any());
    }

    @Test
    @DisplayName("if Stripe fails, the exclusive hold is let go")
    void exclusiveHoldReleasedOnStripeError() throws StripeException {
        when(stripe.createPostCheckout(any(), anyString(), anyString(), anyString(), any(), any(),
            anyString(), anyString(), any())).thenThrow(new com.stripe.exception.ApiConnectionException("down"));
        assertThatThrownBy(() -> selling.checkout("p1", "EXCLUSIVE", buyer))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_GATEWAY));
        ArgumentCaptor<Update> updates = ArgumentCaptor.forClass(Update.class);
        verify(mongo, org.mockito.Mockito.times(2)).updateFirst(any(Query.class), updates.capture(), eq(Posts.class));
        assertThat(updates.getAllValues().get(1).getUpdateObject().get("$unset").toString())
            .contains("sale.exclusiveHoldBuyerId");
    }

    @Test
    @DisplayName("backing out of the exclusive frees it and closes the checkout")
    void releaseExclusive() throws StripeException {
        post.getSale().setExclusiveHoldBuyerId("b1");
        post.getSale().setExclusiveHoldUntil(Instant.now().plusSeconds(600));
        post.getSale().setExclusiveHoldSessionId("cs_9");
        selling.releaseExclusive("p1", user("b2", "other")); // not theirs: nothing happens
        verify(stripe, never()).expireCheckout(anyString());
        selling.releaseExclusive("p1", buyer);
        verify(stripe).expireCheckout("cs_9");
        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
    }

    // ---- webhook ----

    private static final Instant PAID_AT = Instant.parse("2026-12-01T12:00:00Z");

    private Map<String, String> paidMetadata(String tier) {
        return Map.of("postId", "p1", "postTitle", "Night Drive", "tier", tier, "buyerId", "b1",
            "buyerUserName", "buyer", "sellerUserName", "seller");
    }

    @Test
    @DisplayName("a paid exclusive takes the post off sale")
    void exclusiveSale() throws StripeException {
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        assertThat(selling.recordSale("cs_1", "pi_1", paidMetadata("EXCLUSIVE"), "Jane Doe", false, PAID_AT)).isTrue();
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(any(Query.class), update.capture(), eq(Posts.class));
        assertThat((Document) update.getValue().getUpdateObject().get("$set"))
            .containsEntry("sale.exclusiveBuyerId", "b1").containsEntry("price", 0.0);
        verify(stripe, never()).refundInFull(anyString(), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("an exclusive is never sold twice: a second payment is refunded in full")
    void exclusiveSoldTwiceRefunds() throws StripeException {
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Posts.class))).thenReturn(updated(0));
        selling.recordSale("cs_2", "pi_2", paidMetadata("EXCLUSIVE"), null, false, PAID_AT);
        verify(stripe).refundInFull(eq("pi_2"), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("a repeated webhook or a lease doesn't touch the post")
    void leaseOrRepeat() throws StripeException {
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        selling.recordSale("cs_3", "pi_3", paidMetadata("BASIC"), null, false, PAID_AT);
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(false);
        selling.recordSale("cs_1", "pi_1", paidMetadata("EXCLUSIVE"), null, false, PAID_AT);
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
    }

    @Test
    @DisplayName("refunding the exclusive puts the post back on sale")
    void exclusiveRefundReopens() {
        PostPurchase p = new PostPurchase();
        p.setPostId("p1");
        p.setBuyerId("b1");
        p.setTier("EXCLUSIVE");
        post.getSale().setExclusiveBuyerId("b1");
        when(purchases.markRefunded(eq("pi_1"), any())).thenReturn(List.of(p));
        assertThat(selling.recordRefund("pi_1")).isEqualTo(1);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(any(Query.class), update.capture(), eq(Posts.class));
        assertThat((Document) update.getValue().getUpdateObject().get("$set")).containsEntry("price", 25.0);
    }

    @Test
    @DisplayName("an expired exclusive checkout frees the hold")
    void expiredCheckout() {
        selling.checkoutExpired("cs_1", paidMetadata("BASIC"));
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
        selling.checkoutExpired("cs_1", paidMetadata("EXCLUSIVE"));
        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
    }

    // ---- downloads and licences ----

    private PostPurchase bought(String tier, boolean wav) {
        PostPurchase p = new PostPurchase();
        p.setId("pur_1");
        p.setBuyerId("b1");
        p.setSellerId("s1");
        p.setPostId("p1");
        p.setTier(tier);
        p.setStatus(PostPurchase.PAID);
        p.setMp3Key("private/downloads/old.mp3");
        p.setMp3FileName("Night Drive.mp3");
        if (wav) {
            p.setWavKey("private/downloads/old.wav");
            p.setWavFileName("Night Drive.wav");
        }
        return p;
    }

    @Test
    @DisplayName("buyers get only the files their licence includes, as they were when bought")
    void downloads() {
        assertThatThrownBy(() -> selling.download("p1", "MP3", buyer))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));

        when(purchases.paidPurchases("b1", "p1")).thenReturn(List.of(bought("BASIC", false)));
        assertThat(selling.download("p1", "MP3", buyer).url()).isEqualTo("https://signed/private/downloads/old.mp3");
        assertThatThrownBy(() -> selling.download("p1", "WAV", buyer)).hasMessageContaining("doesn't include");

        when(purchases.paidPurchases("b1", "p1")).thenReturn(List.of(bought("BASIC", false), bought("PREMIUM", true)));
        assertThat(selling.download("p1", "wav", buyer).fileName()).isEqualTo("Night Drive.wav");
        assertThat(selling.ownership("p1", buyer).files()).containsExactly("MP3", "WAV");

        // The creator gets everything they uploaded
        assertThat(selling.download("p1", "WAV", seller).url()).isEqualTo("https://signed/private/downloads/a.wav");
        assertThat(selling.ownership("p1", seller).author()).isTrue();
        assertThatThrownBy(() -> selling.download("p1", "BOGUS", buyer))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    @DisplayName("buyers keep their files after the post is deleted")
    void downloadAfterDelete() {
        when(postsRepository.findById("gone")).thenReturn(Optional.empty());
        PostPurchase p = bought("BASIC", false);
        p.setPostId("gone");
        when(purchases.paidPurchases("b1", "gone")).thenReturn(List.of(p));
        assertThat(selling.download("gone", "MP3", buyer).url()).isEqualTo("https://signed/private/downloads/old.mp3");
    }

    @Test
    @DisplayName("a licence is for its buyer (while paid), its seller and featured artists paid from it only")
    void licenceAccess() {
        PostPurchase p = bought("PREMIUM", true);
        p.setShares(new java.util.ArrayList<>(List.of(new Feat.FeatureMe.Entity.SaleShare("f1", "feat", "acct_f", 300))));
        when(purchases.findById("pur_1")).thenReturn(Optional.of(p));
        assertThat(selling.licenseFor("pur_1", buyer)).isSameAs(p);
        assertThat(selling.licenseFor("pur_1", seller)).isSameAs(p);
        assertThat(selling.licenseFor("pur_1", user("f1", "feat"))).isSameAs(p);
        assertThatThrownBy(() -> selling.licenseFor("pur_1", user("z", "z")))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
        p.setStatus(PostPurchase.REFUNDED);
        assertThatThrownBy(() -> selling.licenseFor("pur_1", buyer)).hasMessageContaining("refunded");
        // Sellers and featured artists keep their record of it
        assertThat(selling.licenseFor("pur_1", seller)).isSameAs(p);
        assertThat(selling.licenseFor("pur_1", user("f1", "feat"))).isSameAs(p);
    }

    @Test
    @DisplayName("file names are cleaned of paths and odd characters")
    void cleanNames() {
        assertThat(SellingService.cleanFileName("C:\\Users\\me\\beat?.wav")).isEqualTo("beat.wav");
        assertThat(SellingService.cleanFileName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(SellingService.cleanFileName(null)).isEqualTo("download");
        assertThat(SellingService.baseName("Night/Drive: 2", "x.wav")).isEqualTo("NightDrive 2");
        assertThat(SellingService.baseName("", "my beat.wav")).isEqualTo("my beat");
    }

    // ---- terms ----

    @Test
    @DisplayName("a creator can't list a post until they've agreed to the current seller terms")
    void termsBeforeSelling() throws StripeException {
        when(stripe.accountState("acct_1")).thenReturn(new StripeConnectGateway.AccountState(true, true, true));
        when(mongo.exists(any(Query.class), eq(SellerTermsAcceptance.class))).thenReturn(false);
        assertThatThrownBy(() -> selling.prepareListing(newPost(), prices("BASIC", 25), wav(), null, seller))
            .hasMessageContaining("seller terms")
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> selling.updateListing("p1", Map.of("BASIC", 30.0), seller))
            .hasMessageContaining("seller terms");
        assertThat(uploadedKeys).isEmpty();
        assertThat(selling.sellerStatus(seller).termsAccepted()).isFalse();

        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongo, org.mockito.Mockito.atLeastOnce()).exists(query.capture(), eq(SellerTermsAcceptance.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("userId", "s1")
            .containsEntry("version", SaleTerms.SELLER_VERSION);
    }

    @Test
    @DisplayName("taking a post off sale doesn't need the seller terms")
    void unlistWithoutTerms() {
        when(mongo.exists(any(Query.class), eq(SellerTermsAcceptance.class))).thenReturn(false);
        selling.updateListing("p1", Map.of("BASIC", 0.0), seller);
        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
    }

    @Test
    @DisplayName("agreeing is saved once per version with the time, and only for the current version")
    void acceptTerms() {
        assertThatThrownBy(() -> selling.acceptSellerTerms("2020-01-01", seller)).hasMessageContaining("updated");
        assertThatThrownBy(() -> selling.acceptSellerTerms(null, seller))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
        verify(mongo, never()).upsert(any(Query.class), any(Update.class), eq(SellerTermsAcceptance.class));

        selling.acceptSellerTerms(SaleTerms.SELLER_VERSION, seller);
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).upsert(query.capture(), update.capture(), eq(SellerTermsAcceptance.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("userId", "s1")
            .containsEntry("version", SaleTerms.SELLER_VERSION);
        // Only written on insert, so agreeing again keeps the first time
        assertThat(update.getValue().getUpdateObject().keySet()).containsExactly("$setOnInsert");
        assertThat((Document) update.getValue().getUpdateObject().get("$setOnInsert")).containsKey("acceptedAt");

        when(mongo.upsert(any(Query.class), any(Update.class), eq(SellerTermsAcceptance.class)))
            .thenThrow(new org.springframework.dao.DuplicateKeyException("dup"));
        selling.acceptSellerTerms(SaleTerms.SELLER_VERSION, seller);
    }

    @Test
    @DisplayName("with the tick box on, checkout asks the buyer to agree and notes which terms")
    @SuppressWarnings("unchecked")
    void termsCheckbox() throws StripeException {
        selling = new SellingService(mongo, postsRepository, stripe,
            new SalePricing(15, 300, 500000, new BigDecimal("4.4"), 30), purchases, s3, audio, notifications,
            "https://featureme.test/", true, 7);
        selling.checkout("p1", "BASIC", buyer);
        ArgumentCaptor<Map<String, String>> metadata = ArgumentCaptor.forClass(Map.class);
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(stripe).createPostCheckout(any(), anyString(), anyString(), anyString(), any(),
            metadata.capture(), anyString(), anyString(), message.capture());
        assertThat(metadata.getValue()).containsEntry("termsVersion", SaleTerms.BUYER_VERSION);
        assertThat(message.getValue()).contains("Basic lease", "https://featureme.test/buyer-terms");
    }

    // ---- exclusives and open checkouts ----

    private void openCheckouts(String... sessionThenTier) {
        List<OpenCheckout> open = new ArrayList<>();
        for (int i = 0; i < sessionThenTier.length; i += 2) {
            open.add(new OpenCheckout(sessionThenTier[i], "p1", sessionThenTier[i + 1], Instant.now()));
        }
        when(mongo.find(any(Query.class), eq(OpenCheckout.class))).thenReturn(open);
    }

    @Test
    @DisplayName("every checkout is remembered so it can be closed")
    void checkoutRemembered() {
        selling.checkout("p1", "BASIC", buyer);
        ArgumentCaptor<OpenCheckout> saved = ArgumentCaptor.forClass(OpenCheckout.class);
        verify(mongo).save(saved.capture());
        assertThat(saved.getValue().getSessionId()).isEqualTo("cs_1");
        assertThat(saved.getValue().getPostId()).isEqualTo("p1");
        assertThat(saved.getValue().getTier()).isEqualTo("BASIC");
    }

    @Test
    @DisplayName("selling the exclusive closes everyone else's open checkouts")
    void exclusiveClosesCheckouts() throws StripeException {
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        openCheckouts("cs_1", "EXCLUSIVE", "cs_lease", "BASIC", "cs_lease2", "PREMIUM");
        selling.recordSale("cs_1", "pi_1", paidMetadata("EXCLUSIVE"), null, false, PAID_AT);
        verify(stripe).expireCheckout("cs_lease");
        verify(stripe).expireCheckout("cs_lease2");
        verify(stripe, never()).expireCheckout("cs_1");
    }

    @Test
    @DisplayName("a lease paid after the exclusive is refunded; one paid before it stays, even if its webhook is late")
    void lateLease() throws StripeException {
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        post.getSale().setExclusiveBuyerId("someone");
        post.getSale().setExclusiveSoldAt(PAID_AT);
        selling.recordSale("cs_2", "pi_2", paidMetadata("BASIC"), null, false, PAID_AT.minusSeconds(5));
        verify(stripe, never()).refundInFull(anyString(), anyString(), anyBoolean());
        selling.recordSale("cs_3", "pi_3", paidMetadata("BASIC"), null, false, PAID_AT.plusSeconds(5));
        verify(stripe).refundInFull(eq("pi_3"), anyString(), anyBoolean());
        verify(notifications).notify(eq("buyer"), eq("p1"), any(), org.mockito.ArgumentMatchers.contains("refunded"), any(), eq(PushService.Kind.SALES));
    }

    @Test
    @DisplayName("a late lease whose webhook came before the exclusive's is refunded too")
    void lateLeaseRecordedFirst() throws StripeException {
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        PostPurchase late = bought("BASIC", false);
        late.setPaymentIntentId("pi_late");
        when(purchases.leasesPaidAfter("p1", PAID_AT)).thenReturn(List.of(late));
        selling.recordSale("cs_1", "pi_1", paidMetadata("EXCLUSIVE"), null, false, PAID_AT);
        verify(stripe).refundInFull(eq("pi_late"), anyString(), anyBoolean());
        verify(stripe, never()).refundInFull(eq("pi_1"), anyString(), anyBoolean());
    }

    @Test
    @DisplayName("if Stripe refuses the refund, the buyer isn't told they got one")
    void failedRefundNotAnnounced() throws StripeException {
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        post.getSale().setExclusiveBuyerId("someone");
        post.getSale().setExclusiveSoldAt(PAID_AT);
        org.mockito.Mockito.doThrow(new com.stripe.exception.ApiConnectionException("down"))
            .when(stripe).refundInFull(anyString(), anyString(), anyBoolean());
        selling.recordSale("cs_3", "pi_3", paidMetadata("BASIC"), null, false, PAID_AT.plusSeconds(5));
        verify(notifications, never()).notify(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("refunding one of two exclusive payments by the same buyer keeps the exclusive theirs")
    void doublePaidExclusiveStaysSold() {
        PostPurchase p = bought("EXCLUSIVE", true);
        post.getSale().setExclusiveBuyerId("b1");
        when(purchases.markRefunded(eq("pi_2"), any())).thenReturn(List.of(p));
        when(purchases.ownedTiers("b1", "p1")).thenReturn(EnumSet.of(LicenseTier.EXCLUSIVE));
        selling.recordRefund("pi_2");
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Posts.class));
    }

    @Test
    @DisplayName("taking a licence off sale closes its open checkouts, and only its")
    void offSaleClosesCheckouts() throws StripeException {
        openCheckouts("cs_basic", "BASIC", "cs_premium", "PREMIUM");
        selling.updateListing("p1", Map.of("BASIC", 30.0), seller);
        verify(stripe).expireCheckout("cs_premium");
        verify(stripe, never()).expireCheckout("cs_basic");
    }

    @Test
    @DisplayName("prices can't change if the exclusive sells at the same moment")
    void updateLosesToExclusive() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Posts.class))).thenReturn(updated(0));
        assertThatThrownBy(() -> selling.updateListing("p1", Map.of("BASIC", 30.0), seller))
            .hasMessageContaining("sold exclusively");
    }

    @Test
    @DisplayName("creators see their listings, including ones off sale")
    void ownListings() {
        Posts off = newPost();
        off.setId("p2");
        off.setSale(listing(Map.of(), false, false));
        when(mongo.find(any(Query.class), eq(Posts.class))).thenReturn(List.of(post, off));
        assertThat(selling.ownListings(seller, 0, 20)).extracting(SellingService.OwnListing::saleStatus)
            .containsExactly("FOR_SALE", "OFF_SALE");
    }

    // ---- splits ----

    private User artist(String id, boolean ready) {
        User u = user(id, "artist-" + id);
        if (ready) {
            u.setStripeConnectAccountId("acct_" + id);
            u.setSellerReady(true);
        }
        return u;
    }

    private SaleSplit split(User u, int percent) {
        SaleSplit s = new SaleSplit(u.getId(), u.getUserName(), percent);
        s.setAcceptedAt(Instant.EPOCH);
        return s;
    }

    private void splitPost(User... artists) {
        post.getSale().setSplits(new ArrayList<>(java.util.Arrays.stream(artists).map(u -> split(u, 33)).toList()));
        when(mongo.find(any(Query.class), eq(User.class))).thenReturn(List.of(artists));
    }

    private static SaleShare share(String userId, long cents, String transferId) {
        SaleShare s = new SaleShare(userId, "n-" + userId, "acct_" + userId, cents);
        s.setTransferId(transferId);
        return s;
    }

    private PostPurchase splitSale(SaleShare... shares) {
        PostPurchase p = bought("BASIC", false);
        p.setCurrency("usd");
        p.setPaymentIntentId("pi_1");
        p.setShares(new ArrayList<>(List.of(shares)));
        when(purchases.byPaymentIntent("pi_1")).thenReturn(List.of(p));
        when(purchases.findById("pur_1")).thenReturn(Optional.of(p));
        when(purchases.sharesDue(any(), any())).thenReturn(List.of(p));
        p.setCreatedAt(PAID_AT);
        return p;
    }

    @Test
    @DisplayName("shares are only for invited artists and at most 100% in total")
    void splitsChecked() throws Exception {
        User a = artist("a1", true);
        when(mongo.findOne(any(Query.class), eq(User.class))).thenReturn(a);
        Posts p = newPost();
        p.setFeatures(List.of("artist-a1", "two"));
        Map<String, Double> price = Map.of("BASIC", 25.0);
        for (Map<String, Integer> bad : List.of(Map.of("stranger", 10), Map.of("artist-a1", 101), Map.of("artist-a1", -1),
                Map.of("artist-a1", 60, "two", 41))) {
            assertThatThrownBy(() -> selling.prepareListing(p, new SellingService.ListingRequest(price, "FULL", bad),
                wav(), null, seller)).satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        assertThat(uploadedKeys).isEmpty();
        selling.prepareListing(p, new SellingService.ListingRequest(price, "FULL", Map.of("artist-a1", 40, "two", 0)),
            wav(), null, seller).preview().toFile().delete();
        assertThat(p.getSale().getSplits()).hasSize(1);
        assertThat(p.getSale().getSplits().get(0).getPercent()).isEqualTo(40);
        assertThat(p.getSale().getSplits().get(0).getAcceptedAt()).isNull();
    }

    @Test
    @DisplayName("a split checkout: everyone's cents add up, rounding to the author")
    @SuppressWarnings("unchecked")
    void splitCheckout() throws StripeException {
        splitPost(artist("a1", true), artist("a2", true));
        selling.checkout("p1", "BASIC", buyer);
        ArgumentCaptor<Map<String, String>> metadata = ArgumentCaptor.forClass(Map.class);
        verify(stripe).createPostCheckout(any(), anyString(), anyString(), anyString(), any(),
            metadata.capture(), anyString(), anyString(), any());
        List<SaleShare> shares = PostPurchaseService.sharesFrom(metadata.getValue());
        // 85% of $25 is $21.25; 33% of it is $7.01 (rounded down), twice
        assertThat(shares).extracting(SaleShare::getCents).containsExactly(723L, 701L, 701L);
        assertThat(shares).extracting(SaleShare::getAccountId).containsExactly("acct_1", "acct_a1", "acct_a2");
        assertThat(metadata.getValue()).containsEntry("sellerCents", "723");
    }

    @Test
    @DisplayName("can't be bought until every artist with a share has accepted and set up payouts")
    void splitWaits() {
        splitPost(artist("a1", true), artist("a2", false));
        assertThatThrownBy(() -> selling.checkout("p1", "BASIC", buyer)).hasMessageContaining("setting up payouts");
        assertThat(selling.listing("p1", seller).waitingFor()).containsExactly("artist-a2");
        // Who exactly is the author's business
        assertThat(selling.listing("p1", buyer).waitingFor()).containsExactly("a featured artist");

        splitPost(artist("a1", true));
        post.getSale().getSplits().get(0).setAcceptedAt(null);
        assertThatThrownBy(() -> selling.checkout("p1", "BASIC", buyer)).hasMessageContaining("setting up payouts");
    }

    @Test
    @DisplayName("nothing sells while feature requests are still open")
    void notPublished() {
        post.setStatus("PARTIALLY_APPROVED");
        assertThatThrownBy(() -> selling.checkout("p1", "BASIC", buyer)).hasMessageContaining("isn't for sale");
    }

    @Test
    @DisplayName("a paid split sale pays each person once")
    void paysShares() throws StripeException {
        splitSale(share("s1", 1424, null), share("a1", 701, "tr_old"), share("a2", 0, null));
        when(stripe.chargeOf("pi_1")).thenReturn("ch_1");
        when(stripe.transferShare("pi_1", "ch_1", "acct_s1", "s1", 1424, "usd", PAID_AT)).thenReturn("tr_1");
        selling.payDueShares(PAID_AT.plus(java.time.Duration.ofDays(8)));
        verify(purchases).markSharePaid("pur_1", "s1", "tr_1");
        verify(stripe, org.mockito.Mockito.times(1)).transferShare(any(), any(), any(), any(), anyLong(), any(), any());
    }

    @Test
    @DisplayName("if one transfer fails the others still go, and it's tried again next time")
    void shareFailureRetried() throws StripeException {
        splitSale(share("s1", 1424, null), share("a1", 701, null));
        when(stripe.chargeOf("pi_1")).thenReturn("ch_1");
        when(stripe.transferShare(any(), any(), eq("acct_s1"), any(), anyLong(), any(), any()))
            .thenThrow(new com.stripe.exception.ApiConnectionException("down")).thenReturn("tr_1");
        when(stripe.transferShare(any(), any(), eq("acct_a1"), any(), anyLong(), any(), any())).thenReturn("tr_2");
        selling.payDueShares(PAID_AT);
        verify(purchases).markSharePaid("pur_1", "a1", "tr_2");
        verify(purchases, never()).markSharePaid(eq("pur_1"), eq("s1"), any());
        selling.payDueShares(PAID_AT);
        verify(purchases).markSharePaid("pur_1", "s1", "tr_1");
    }

    @Test
    @DisplayName("nobody's paid when the sale is recorded, only once it's 7 days old")
    void paidAfterHold() throws StripeException {
        splitSale(share("s1", 2125, null));
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        selling.recordSale("cs_1", "pi_1", paidMetadata("BASIC"), null, false, PAID_AT);
        verify(stripe, never()).transferShare(any(), any(), any(), any(), anyLong(), any(), any());
        Instant now = PAID_AT.plusSeconds(1);
        selling.payDueShares(now);
        verify(purchases).sharesDue(now.minus(java.time.Duration.ofDays(7)), now.minus(java.time.Duration.ofDays(45)));
    }

    @Test
    @DisplayName("the hold can be set to 0 for testing, but not below")
    void holdSetting() {
        SalePricing pricing = new SalePricing(15, 300, 500000, new BigDecimal("4.4"), 30);
        new SellingService(mongo, postsRepository, stripe, pricing, purchases, s3, audio, notifications,
            "https://featureme.test/", false, 0).payDueShares(PAID_AT);
        verify(purchases).sharesDue(PAID_AT, PAID_AT.minus(java.time.Duration.ofDays(45)));
        assertThatThrownBy(() -> new SellingService(mongo, postsRepository, stripe, pricing, purchases, s3, audio,
            notifications, "https://featureme.test/", false, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("a sale with no split still pays the author by transfer")
    @SuppressWarnings("unchecked")
    void unsplitShare() throws StripeException {
        selling.checkout("p1", "BASIC", buyer);
        ArgumentCaptor<Map<String, String>> metadata = ArgumentCaptor.forClass(Map.class);
        verify(stripe).createPostCheckout(any(), anyString(), anyString(), anyString(), any(), metadata.capture(),
            anyString(), anyString(), any());
        List<SaleShare> shares = PostPurchaseService.sharesFrom(metadata.getValue());
        assertThat(shares).hasSize(1);
        assertThat(shares.get(0).getAccountId()).isEqualTo("acct_1");
        assertThat(shares.get(0).getCents()).isEqualTo(2125);
    }

    @Test
    @DisplayName("a sale refunded while it's being paid is taken back")
    void refundedWhilePaying() throws StripeException {
        PostPurchase before = splitSale(share("s1", 1424, null));
        PostPurchase after = bought("BASIC", false);
        after.setStatus(PostPurchase.REFUNDED);
        after.setShares(List.of(share("s1", 1424, "tr_1")));
        when(stripe.chargeOf("pi_1")).thenReturn("ch_1");
        when(stripe.transferShare(any(), any(), any(), any(), anyLong(), any(), any())).thenReturn("tr_1");
        when(purchases.findById("pur_1")).thenReturn(Optional.of(before)).thenReturn(Optional.of(after));
        when(purchases.byPaymentIntent("pi_1")).thenReturn(List.of(after));
        selling.payDueShares(PAID_AT);
        verify(stripe).reverseTransfer("tr_1");
    }

    @Test
    @DisplayName("a share that couldn't be taken back is tried again by the hourly job")
    void takeBackRetried() throws StripeException {
        PostPurchase p = splitSale(share("s1", 1424, "tr_1"));
        p.setStatus(PostPurchase.REFUNDED);
        when(purchases.sharesDue(any(), any())).thenReturn(List.of());
        when(purchases.sharesToTakeBack()).thenReturn(List.of(p));
        selling.payDueShares(PAID_AT);
        verify(purchases).markShareReversed("pur_1", "s1");
    }

    @Test
    @DisplayName("a refunded or disputed sale pays nobody")
    void noSharesUnlessPaid() throws StripeException {
        PostPurchase p = splitSale(share("s1", 1424, null));
        for (String status : List.of(PostPurchase.REFUNDED, PostPurchase.DISPUTED)) {
            p.setStatus(status);
            selling.payDueShares(PAID_AT.plus(java.time.Duration.ofDays(8)));
        }
        verify(stripe, never()).transferShare(any(), any(), any(), any(), anyLong(), any(), any());
    }

    @Test
    @DisplayName("a refund takes back every paid share once, and is retried if one can't be taken back")
    void refundReversesShares() throws StripeException {
        SaleShare done = share("a2", 100, "tr_3");
        done.setReversed(true);
        PostPurchase p = splitSale(share("s1", 1424, "tr_1"), share("a1", 701, "tr_2"), done);
        p.setStatus(PostPurchase.REFUNDED);
        when(purchases.markRefunded(eq("pi_1"), any())).thenReturn(List.of());
        org.mockito.Mockito.doThrow(new com.stripe.exception.ApiConnectionException("down")).when(stripe).reverseTransfer("tr_1");
        assertThatThrownBy(() -> selling.recordRefund("pi_1")).isInstanceOf(IllegalStateException.class);
        verify(purchases).markShareReversed("pur_1", "a1");
        verify(purchases, never()).markShareReversed("pur_1", "s1");
        verify(stripe, never()).reverseTransfer("tr_3");
    }

    @Test
    @DisplayName("a split payment that comes too late is refunded without paying anyone")
    void lateSplitLease() throws StripeException {
        splitSale(share("s1", 1424, null));
        when(purchases.recordPaid(anyString(), anyString(), any(), any(), anyBoolean(), any())).thenReturn(true);
        post.getSale().setExclusiveBuyerId("someone");
        post.getSale().setExclusiveSoldAt(PAID_AT);
        Map<String, String> metadata = new LinkedHashMap<>(paidMetadata("BASIC"));
        metadata.put("share0", "s1|acct_1|1424|seller");
        selling.recordSale("cs_3", "pi_1", metadata, null, false, PAID_AT.plusSeconds(5));
        verify(stripe).refundInFull("pi_1", "exclusive_already_sold", true);
        verify(purchases).markRefunded(eq("pi_1"), any());
        verify(stripe, never()).transferShare(any(), any(), any(), any(), anyLong(), any(), any());
    }

    @Test
    @DisplayName("an artist sees only their own share, in dollars per licence")
    void ownSplitOnly() {
        User a = artist("a1", true);
        splitPost(a, artist("a2", true));
        when(postsRepository.findAllById(List.of("p1"))).thenReturn(List.of(post));
        List<SellingService.MySplit> mine = selling.mySplits(List.of("p1"), a);
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).percent()).isEqualTo(33);
        assertThat(mine.get(0).tiers().get(0).yourCents()).isEqualTo(701);
        assertThat(selling.mySplits(List.of("p1"), buyer)).isEmpty();
    }
}
