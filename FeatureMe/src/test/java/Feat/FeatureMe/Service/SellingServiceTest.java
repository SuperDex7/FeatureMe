package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import com.stripe.exception.StripeException;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.PostsRepository;

@DisplayName("Selling posts")
class SellingServiceTest {

    private MongoTemplate mongo;
    private PostsRepository postsRepository;
    private StripeConnectGateway stripe;
    private PostPurchaseService purchases;
    private S3Service s3;
    private SellingService selling;

    private User seller;
    private User buyer;
    private Posts post;

    @BeforeEach
    void setUp() throws StripeException {
        mongo = mock(MongoTemplate.class);
        postsRepository = mock(PostsRepository.class);
        stripe = mock(StripeConnectGateway.class);
        purchases = mock(PostPurchaseService.class);
        s3 = mock(S3Service.class);
        SalePricing pricing = new SalePricing(15, 300, 50000, new BigDecimal("4.4"), 30);
        selling = new SellingService(mongo, postsRepository, stripe, pricing, purchases, s3, "https://featureme.test/");

        seller = user("s1", "seller");
        seller.setStripeConnectAccountId("acct_1");
        seller.setSellerReady(true);
        buyer = user("b1", "buyer");

        post = new Posts();
        post.setId("p1");
        post.setTitle("Night Drive");
        post.setAuthor(seller);
        post.setStatus("PUBLISHED");
        post.setSalePrice(500);
        post.setDownloadKey("private/downloads/abc.wav");
        post.setDownloadFileName("Night Drive.wav");
        when(postsRepository.findById("p1")).thenReturn(Optional.of(post));
        when(purchases.paidPurchase(anyString(), anyString())).thenReturn(Optional.empty());
        when(purchases.salesOf(anyString())).thenReturn(new PostPurchaseService.SalesSummary(0, 0));
        when(stripe.createPostCheckout(any(), anyString(), anyString(), anyString(), any(), any(), anyString(), anyString()))
            .thenReturn(new StripeConnectGateway.Checkout("cs_1", "https://checkout.stripe.test/cs_1"));
        when(s3.privateDownloadUrl(anyString(), any(), any())).thenAnswer(i -> "https://signed/" + i.getArgument(0));
    }

    private static User user(String id, String name) {
        User u = new User();
        u.setId(id);
        u.setUserName(name);
        u.setEmail(name + "@example.com");
        return u;
    }

    private static MockMultipartFile file(String name) {
        return new MockMultipartFile("download", name, "audio/wav", new byte[] { 1, 2, 3 });
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((SaleException) e).status();
    }

    // ---- listing ----

    @Test
    @DisplayName("a free post stays free and uploads nothing extra")
    void freePost() {
        Posts p = new Posts();
        p.setFreeDownload(true);
        selling.prepareListing(p, 0, file("x.wav"), user("u", "u"));
        assertThat(p.getPriceCents()).isZero();
        assertThat(p.getDownloadKey()).isNull();
        assertThat(p.isFreeDownload()).isTrue();
        verify(s3, never()).uploadPrivateFile(anyString(), any(Path.class), anyLong());
    }

    @Test
    @DisplayName("a paid post uploads the download privately and turns off free download")
    void paidPost() {
        Posts p = new Posts();
        p.setFreeDownload(true);
        selling.prepareListing(p, 4.99, file("My Beat.WAV"), seller);
        assertThat(p.getPriceCents()).isEqualTo(499);
        assertThat(p.getPrice()).isEqualTo(4.99);
        assertThat(p.getDownloadKey()).startsWith("private/downloads/").endsWith(".wav");
        assertThat(p.getDownloadFileName()).isEqualTo("My Beat.WAV");
        assertThat(p.isFreeDownload()).isFalse();
        verify(s3).uploadPrivateFile(eq(p.getDownloadKey()), any(Path.class), eq(3L));
    }

    @Test
    @DisplayName("selling needs payouts set up, a file, an allowed type and an allowed price")
    void listingRules() {
        assertThatThrownBy(() -> selling.prepareListing(new Posts(), 5, file("a.wav"), user("u", "u")))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT))
            .hasMessageContaining("Set up payouts");
        assertThatThrownBy(() -> selling.prepareListing(new Posts(), 5, null, seller))
            .hasMessageContaining("Add the file");
        assertThatThrownBy(() -> selling.prepareListing(new Posts(), 5, file("a.exe"), seller))
            .hasMessageContaining("MP3, WAV or ZIP");
        assertThatThrownBy(() -> selling.prepareListing(new Posts(), 2, file("a.wav"), seller))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST))
            .hasMessageContaining("$3.00");
        verify(s3, never()).uploadPrivateFile(anyString(), any(Path.class), anyLong());
    }

    @Test
    @DisplayName("a creator whose Stripe sign-up isn't finished can't sell yet")
    void unfinishedPayouts() throws StripeException {
        User pending = user("s2", "pending");
        pending.setStripeConnectAccountId("acct_2");
        when(stripe.accountState("acct_2")).thenReturn(new StripeConnectGateway.AccountState(false, true, false));
        assertThatThrownBy(() -> selling.prepareListing(new Posts(), 5, file("a.wav"), pending))
            .hasMessageContaining("Finish setting up payouts");
    }

    @Test
    @DisplayName("file names are cleaned of paths and odd characters")
    void cleanNames() {
        assertThat(SellingService.cleanFileName("C:\\Users\\me\\beat.wav")).isEqualTo("beat.wav");
        assertThat(SellingService.cleanFileName("../../etc/x\"y\r\n.mp3")).isEqualTo("xy.mp3");
        assertThat(SellingService.cleanFileName(null)).isEqualTo("download");
    }

    // ---- checkout ----

    @Test
    @DisplayName("checkout charges price + service fee and sends the creator's share to their account")
    @SuppressWarnings("unchecked")
    void checkout() throws StripeException {
        String url = selling.checkout("p1", buyer);
        assertThat(url).isEqualTo("https://checkout.stripe.test/cs_1");

        ArgumentCaptor<SalePricing.Quote> quote = ArgumentCaptor.forClass(SalePricing.Quote.class);
        ArgumentCaptor<Map<String, String>> meta = ArgumentCaptor.forClass(Map.class);
        verify(stripe).createPostCheckout(quote.capture(), eq("acct_1"), eq("Night Drive"), eq("seller"),
            eq("buyer@example.com"), meta.capture(),
            eq("https://featureme.test/post/p1?purchase=success"), eq("https://featureme.test/post/p1?purchase=canceled"));
        assertThat(quote.getValue().priceCents()).isEqualTo(500);
        assertThat(quote.getValue().sellerCents()).isEqualTo(425);
        assertThat(meta.getValue())
            .containsEntry("kind", "post_purchase")
            .containsEntry("postId", "p1")
            .containsEntry("buyerId", "b1")
            .containsEntry("sellerId", "s1")
            .containsEntry("priceCents", "500")
            .containsEntry("sellerCents", "425")
            .containsEntry("downloadKey", "private/downloads/abc.wav");
    }

    @Test
    @DisplayName("can't buy your own post, a post you own, a free post, or from a creator who can't be paid")
    void checkoutRules() {
        assertThatThrownBy(() -> selling.checkout("p1", seller)).hasMessageContaining("your own post");

        when(purchases.paidPurchase("b1", "p1")).thenReturn(Optional.of(new PostPurchase()));
        assertThatThrownBy(() -> selling.checkout("p1", buyer)).hasMessageContaining("already own");
        when(purchases.paidPurchase("b1", "p1")).thenReturn(Optional.empty());

        seller.setSellerReady(false);
        assertThatThrownBy(() -> selling.checkout("p1", buyer)).hasMessageContaining("can't take payments");
        seller.setSellerReady(true);

        post.setStatus("DRAFT");
        assertThatThrownBy(() -> selling.checkout("p1", buyer)).hasMessageContaining("isn't for sale");
        post.setStatus("PUBLISHED");

        post.setSalePrice(0);
        assertThatThrownBy(() -> selling.checkout("p1", buyer)).hasMessageContaining("isn't for sale");
    }

    // ---- downloads ----

    @Test
    @DisplayName("only buyers and the creator get a download link")
    void downloadAccess() {
        assertThatThrownBy(() -> selling.download("p1", buyer))
            .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.FORBIDDEN));

        assertThat(selling.download("p1", seller).url()).isEqualTo("https://signed/private/downloads/abc.wav");

        PostPurchase bought = new PostPurchase();
        bought.setDownloadKey("private/downloads/old.wav");
        bought.setDownloadFileName("old.wav");
        when(purchases.paidPurchase("b1", "p1")).thenReturn(Optional.of(bought));
        SellingService.DownloadLink link = selling.download("p1", buyer);
        assertThat(link.url()).isEqualTo("https://signed/private/downloads/abc.wav"); // the post's current file
        assertThat(link.fileName()).isEqualTo("Night Drive.wav");
    }

    @Test
    @DisplayName("buyers keep their download after the post is deleted")
    void downloadAfterDelete() {
        when(postsRepository.findById("p1")).thenReturn(Optional.empty());
        PostPurchase bought = new PostPurchase();
        bought.setDownloadKey("private/downloads/abc.wav");
        bought.setDownloadFileName("Night Drive.wav");
        when(purchases.paidPurchase("b1", "p1")).thenReturn(Optional.of(bought));
        assertThat(selling.download("p1", buyer).url()).isEqualTo("https://signed/private/downloads/abc.wav");
    }

    @Test
    @DisplayName("the post JSON from the client can't set the charged price or the private file")
    void clientCantSetSaleFields() throws Exception {
        String json = "{\"title\":\"x\",\"price\":5,\"priceCents\":1,\"salePrice\":1,"
            + "\"downloadKey\":\"private/downloads/someone-elses.wav\",\"downloadFileName\":\"a\",\"downloadSize\":9}";
        Posts parsed;
        try {
            parsed = new com.fasterxml.jackson.databind.ObjectMapper().readValue(json, Posts.class);
        } catch (com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException e) {
            return; // rejected outright is fine too
        }
        assertThat(parsed.getPriceCents()).isZero();
        assertThat(parsed.getDownloadKey()).isNull();
        assertThat(parsed.getDownloadSize()).isZero();
        assertThat(parsed.getPrice()).isEqualTo(5.0); // only the requested price, which prepareListing checks
    }
}
