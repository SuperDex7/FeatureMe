package Feat.FeatureMe.Controller;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.PostDownloadService;
import Feat.FeatureMe.Service.PostPurchaseService;
import Feat.FeatureMe.Service.PostsService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.SalePricing;
import Feat.FeatureMe.Service.SellingService;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/**
 * Buying and selling posts. Everything here needs a login except the price
 * quote. Purchases are recorded by the Stripe webhook (StripeController), not
 * here.
 */
@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {

    private final SellingService selling;
    private final PostPurchaseService purchases;
    private final UserService userService;
    private final PostDownloadService postDownloadService;
    private final PostsService postsService;

    public PurchaseController(SellingService selling, PostPurchaseService purchases, UserService userService,
            PostDownloadService postDownloadService, PostsService postsService) {
        this.selling = selling;
        this.purchases = purchases;
        this.userService = userService;
        this.postDownloadService = postDownloadService;
        this.postsService = postsService;
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) {
            throw new SaleException(HttpStatus.UNAUTHORIZED, "Log in first.");
        }
        return userService.findByUsernameOrEmail(authentication.getName())
            .orElseThrow(() -> new SaleException(HttpStatus.UNAUTHORIZED, "Log in first."));
    }

    // ---- Creators ----------------------------------------------------------

    @GetMapping("/seller")
    public SellingService.SellerStatus sellerStatus() {
        return selling.sellerStatus(currentUser());
    }

    @PostMapping("/seller/onboard")
    public Map<String, String> onboard() {
        return Map.of("url", selling.onboardingLink(currentUser()));
    }

    @PostMapping("/seller/dashboard")
    public Map<String, String> dashboard() {
        return Map.of("url", selling.dashboardLink(currentUser()));
    }

    /** Sets or changes the price of your own post (0 stops selling it), optionally with a new download file */
    @PutMapping("/posts/{postId}/listing")
    public Map<String, Object> updateListing(@PathVariable String postId, @RequestParam double price,
            @RequestPart(value = "download", required = false) MultipartFile download) {
        Posts post = selling.updateListing(postId, price, download, currentUser());
        return Map.of("price", post.getPriceCents() / 100.0, "forSale", post.isForSale(),
            "downloadFileName", post.getDownloadFileName() == null ? "" : post.getDownloadFileName());
    }

    // ---- Buyers ------------------------------------------------------------

    /** What the buyer will pay (public) */
    @GetMapping("/quote/{postId}")
    public SalePricing.Quote quote(@PathVariable String postId) {
        return selling.quote(postId);
    }

    @PostMapping("/checkout/{postId}")
    public Map<String, String> checkout(@PathVariable String postId) {
        return Map.of("url", selling.checkout(postId, currentUser()));
    }

    /** Which of these posts (comma-separated ids, up to 100) you own */
    @GetMapping("/owned")
    public List<String> owned(@RequestParam String ids) {
        List<String> postIds = Arrays.stream(ids.split(",")).map(String::trim).filter(s -> !s.isEmpty())
            .distinct().limit(100).toList();
        if (postIds.isEmpty()) return List.of();
        return purchases.ownedPostIds(currentUser().getId(), postIds);
    }

    public record PurchaseSummary(String postId, String title, long priceCents, String status, String purchasedAt,
            String sellerUserName) { }

    /** Your purchases, newest first */
    @GetMapping("/mine")
    public List<PurchaseSummary> mine(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safeSize = Math.max(1, Math.min(size, 50));
        return purchases.purchasesOf(currentUser().getId(), Math.max(0, page), safeSize).stream()
            .map(PurchaseController::summary).toList();
    }

    private static PurchaseSummary summary(PostPurchase p) {
        return new PurchaseSummary(p.getPostId(), p.getPostTitle(), p.getPriceCents(), p.getStatus(),
            p.getCreatedAt() == null ? null : p.getCreatedAt().toString(), p.getSellerUserName());
    }

    /** A 5-minute link to the paid file, for its buyer or its creator */
    @GetMapping("/download/{postId}")
    public SellingService.DownloadLink download(@PathVariable String postId) {
        User user = currentUser();
        SellingService.DownloadLink link = selling.download(postId, user);
        try {
            postDownloadService.createDownload(postId, user.getId(), user.getUserName());
            postsService.incrementTotalDownloads(postId);
        } catch (RuntimeException e) {
            // Download stats must never block the buyer's file
            System.err.println("Couldn't record download of " + postId + ": " + e.getMessage());
        }
        return link;
    }
}
