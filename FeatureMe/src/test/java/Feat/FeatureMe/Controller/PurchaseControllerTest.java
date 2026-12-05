package Feat.FeatureMe.Controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.CachedUserDetailsService;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.PostDownloadService;
import Feat.FeatureMe.Service.PostPurchaseService;
import Feat.FeatureMe.Service.PostsService;
import Feat.FeatureMe.Service.RateLimitingService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.PurchaseReportService;
import Feat.FeatureMe.Service.SellingService;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.SecurityConfig;

@WebMvcTest(controllers = PurchaseController.class)
@Import({ SecurityConfig.class, SaleException.Handler.class })
@TestPropertySource(properties = "resend.api.key=test-key")
@DisplayName("Purchase endpoints")
class PurchaseControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private SellingService selling;
    @MockitoBean private PostPurchaseService purchases;
    @MockitoBean private UserService userService;
    @MockitoBean private PostDownloadService postDownloadService;
    @MockitoBean private PostsService postsService;
    @MockitoBean private PurchaseReportService reports;
    @MockitoBean private Feat.FeatureMe.Service.AppleLicenceService appleLicences;
    @MockitoBean private JwtService jwtService;
    @MockitoBean private CachedUserDetailsService cachedUserDetailsService;
    @MockitoBean private RateLimitingService rateLimitingService;

    private User buyer;

    @BeforeEach
    void setUp() {
        when(rateLimitingService.isWithinRateLimit(anyString(), anyString())).thenReturn(true);
        when(rateLimitingService.getRateLimitInfo(anyString(), any()))
            .thenReturn(new RateLimitingService.RateLimitInfo(0, 100, 60));
        buyer = new User();
        buyer.setId("b1");
        buyer.setUserName("buyer");
        buyer.setEmail("buyer@example.com");
        when(userService.findByUsernameOrEmail("buyer@example.com")).thenReturn(Optional.of(buyer));
    }

    @Test
    @DisplayName("anyone can see the licences and prices")
    void quoteIsPublic() throws Exception {
        when(selling.listing(eq("p1"), any())).thenReturn(new SellingService.ListingView("FOR_SALE", 3, "FULL", false,
            List.of(new SellingService.TierOffer("BASIC", "Basic lease", 300, 46, 346, 255, List.of("MP3"), List.of("x"))),
            "usd", List.of()));
        mockMvc.perform(get("/api/purchases/quote/p1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.salesCount").value(3))
            .andExpect(jsonPath("$.tiers[0].totalCents").value(346))
            .andExpect(jsonPath("$.tiers[0].files[0]").value("MP3"));
    }

    @Test
    @DisplayName("buying and downloading need a login")
    void loginRequired() throws Exception {
        mockMvc.perform(post("/api/purchases/checkout/p1").param("tier", "BASIC").with(csrf()))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/purchases/download/p1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/purchases/seller")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/purchases/my-splits").param("ids", "p1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/purchases/seller/listings")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/purchases/license/pur_1")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/purchases/report/p1").with(csrf()).contentType("application/json")
            .content("{\"reason\":\"WRONG_FILE\"}")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/purchases/seller/terms").with(csrf()).contentType("application/json")
            .content("{\"version\":\"x\"}")).andExpect(status().isUnauthorized());
        verify(selling, never()).checkout(anyString(), any(), any());
        verify(selling, never()).acceptSellerTerms(any(), any());
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("agreeing to the seller terms sends the version that was shown")
    void acceptTerms() throws Exception {
        mockMvc.perform(post("/api/purchases/seller/terms").with(csrf()).contentType("application/json")
            .content("{\"version\":\"2026-12-02\"}")).andExpect(status().isOk());
        verify(selling).acceptSellerTerms("2026-12-02", buyer);
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("checkout returns Stripe's URL, and problems come back as a readable error")
    void checkout() throws Exception {
        when(selling.checkout(eq("p1"), eq("PREMIUM"), any())).thenReturn("https://checkout.stripe.test/cs_1");
        mockMvc.perform(post("/api/purchases/checkout/p1").param("tier", "PREMIUM").with(csrf()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.url").value("https://checkout.stripe.test/cs_1"));

        when(selling.checkout(eq("p2"), any(), any())).thenThrow(new SaleException(HttpStatus.CONFLICT, "You already own this licence."));
        mockMvc.perform(post("/api/purchases/checkout/p2").param("tier", "BASIC").with(csrf()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("You already own this licence."));
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("the licence downloads as a PDF")
    void licencePdf() throws Exception {
        PostPurchase p = new PostPurchase();
        p.setId("pur_1");
        p.setPostTitle("Night Drive");
        p.setTier("PREMIUM");
        p.setSellerUserName("seller");
        p.setBuyerUserName("buyer");
        p.setMp3Key("k");
        when(selling.licenseFor("pur_1", buyer)).thenReturn(p);
        byte[] body = mockMvc.perform(get("/api/purchases/license/pur_1"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                .contentType("application/pdf"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                .string("Content-Disposition", org.hamcrest.Matchers.containsString("Night Drive - licence.pdf")))
            .andReturn().getResponse().getContentAsByteArray();
        org.assertj.core.api.Assertions.assertThat(new String(body, 0, 5)).isEqualTo("%PDF-");
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("buyers can report a purchase")
    void report() throws Exception {
        mockMvc.perform(post("/api/purchases/report/p1").with(csrf()).contentType("application/json")
                .content("{\"reason\":\"WRONG_FILE\",\"details\":\"silent file\"}"))
            .andExpect(status().isOk());
        verify(reports).report("p1", "WRONG_FILE", "silent file", buyer);
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("a download is counted for the post's stats")
    void downloadCounts() throws Exception {
        when(selling.download(eq("p1"), eq("WAV"), any())).thenReturn(new SellingService.DownloadLink("https://signed/x", "x.wav"));
        mockMvc.perform(get("/api/purchases/download/p1").param("file", "WAV"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.url").value("https://signed/x"));
        verify(postDownloadService).createDownload("p1", "b1", "buyer");
        verify(postsService).incrementTotalDownloads("p1");
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("owned checks at most 100 ids")
    void ownedCapped() throws Exception {
        String ids = String.join(",", java.util.stream.IntStream.range(0, 150).mapToObj(i -> "p" + i).toList());
        when(purchases.ownedPostIds(eq("b1"), any())).thenReturn(List.of("p3"));
        mockMvc.perform(get("/api/purchases/owned").param("ids", ids))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0]").value("p3"));
        verify(purchases).ownedPostIds(eq("b1"), org.mockito.ArgumentMatchers.argThat(list -> list.size() == 100));
    }
}
