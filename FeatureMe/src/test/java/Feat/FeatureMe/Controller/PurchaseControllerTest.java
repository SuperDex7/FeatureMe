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

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.CachedUserDetailsService;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.PostDownloadService;
import Feat.FeatureMe.Service.PostPurchaseService;
import Feat.FeatureMe.Service.PostsService;
import Feat.FeatureMe.Service.RateLimitingService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.SalePricing;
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
    @DisplayName("anyone can see a price quote")
    void quoteIsPublic() throws Exception {
        when(selling.quote("p1")).thenReturn(new SalePricing.Quote(300, 46, 346, 45, 255, "usd"));
        mockMvc.perform(get("/api/purchases/quote/p1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalCents").value(346))
            .andExpect(jsonPath("$.serviceFeeCents").value(46));
    }

    @Test
    @DisplayName("buying and downloading need a login")
    void loginRequired() throws Exception {
        mockMvc.perform(post("/api/purchases/checkout/p1").with(csrf())).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/purchases/download/p1")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/purchases/seller")).andExpect(status().isUnauthorized());
        verify(selling, never()).checkout(anyString(), any());
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("checkout returns Stripe's URL, and problems come back as a readable error")
    void checkout() throws Exception {
        when(selling.checkout(eq("p1"), any())).thenReturn("https://checkout.stripe.test/cs_1");
        mockMvc.perform(post("/api/purchases/checkout/p1").with(csrf()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.url").value("https://checkout.stripe.test/cs_1"));

        when(selling.checkout(eq("p2"), any())).thenThrow(new SaleException(HttpStatus.CONFLICT, "You already own this."));
        mockMvc.perform(post("/api/purchases/checkout/p2").with(csrf()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("You already own this."));
    }

    @Test
    @WithMockUser(username = "buyer@example.com")
    @DisplayName("a download is counted for the post's stats")
    void downloadCounts() throws Exception {
        when(selling.download(eq("p1"), any())).thenReturn(new SellingService.DownloadLink("https://signed/x", "x.wav"));
        mockMvc.perform(get("/api/purchases/download/p1"))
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
