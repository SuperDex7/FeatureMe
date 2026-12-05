package Feat.FeatureMe.Controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.PostDownloadService;
import Feat.FeatureMe.Service.PostPurchaseService;
import Feat.FeatureMe.Service.PostsService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.LicensePdf;
import Feat.FeatureMe.Service.PurchaseReportService;
import Feat.FeatureMe.Service.AppleLicenceService;
import Feat.FeatureMe.Service.AppleSubscriptionService;
import Feat.FeatureMe.Service.SellingService;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/**
 * Buying and selling licences for posts. Everything here needs a login
 * except the listing (quote). Purchases are recorded by the Stripe webhook (StripeController), not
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
    private final PurchaseReportService reports;
    private final AppleLicenceService appleLicences;

    public PurchaseController(SellingService selling, PostPurchaseService purchases, UserService userService,
            PostDownloadService postDownloadService, PostsService postsService, PurchaseReportService reports,
            AppleLicenceService appleLicences) {
        this.reports = reports;
        this.appleLicences = appleLicences;
        this.selling = selling;
        this.purchases = purchases;
        this.userService = userService;
        this.postDownloadService = postDownloadService;
        this.postsService = postsService;
    }

    private User currentUserOrNull() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!AuthUtils.isLoggedIn(authentication)) return null;
        return userService.findByUsernameOrEmail(authentication.getName()).orElse(null);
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

    public record TermsRequest(String version) { }

    /** Agreeing to the seller terms (the version the page showed) */
    @PostMapping("/seller/terms")
    public Map<String, Boolean> acceptTerms(@RequestBody TermsRequest body) {
        selling.acceptSellerTerms(body == null ? null : body.version(), currentUser());
        return Map.of("accepted", true);
    }

    @PostMapping("/seller/onboard")
    public Map<String, String> onboard() {
        return Map.of("url", selling.onboardingLink(currentUser()));
    }

    @PostMapping("/seller/dashboard")
    public Map<String, String> dashboard() {
        return Map.of("url", selling.dashboardLink(currentUser()));
    }

    /** Changes which licences are on sale and their prices, e.g. {"prices": {"BASIC": 25, "EXCLUSIVE": 0}} */
    @PutMapping("/posts/{postId}/listing")
    public Map<String, Object> updateListing(@PathVariable String postId, @RequestBody ListingUpdate body) {
        Posts post = selling.updateListing(postId, body == null ? null : body.prices(), currentUser());
        return Map.of("price", post.getPrice(), "saleStatus", String.valueOf(post.saleStatus()));
    }

    public record ListingUpdate(Map<String, Double> prices) { }

    /** The creator's posts that were uploaded for sale, newest first */
    @GetMapping("/seller/listings")
    public List<SellingService.OwnListing> listings(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return selling.ownListings(currentUser(), Math.max(0, page), Math.max(1, Math.min(size, 50)));
    }

    /** Your share of these posts' sales (comma-separated ids), shown before you accept a feature request */
    @GetMapping("/my-splits")
    public List<SellingService.MySplit> mySplits(@RequestParam String ids) {
        List<String> postIds = Arrays.stream(ids.split(",")).map(String::trim).filter(s -> !s.isEmpty())
            .distinct().toList();
        return postIds.isEmpty() ? List.of() : selling.mySplits(postIds, currentUser());
    }

    /** Recent sales for the Selling page */
    @GetMapping("/seller/sales")
    public List<SaleSummary> sales(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safeSize = Math.max(1, Math.min(size, 50));
        String userId = currentUser().getId();
        return purchases.recentSales(userId, Math.max(0, page), safeSize).stream()
            .map(p -> new SaleSummary(p.getId(), p.getPostId(), p.getPostTitle(), p.getTier(), p.centsFor(userId),
                p.getStatus(), p.getCreatedAt() == null ? null : p.getCreatedAt().toString(), p.getBuyerUserName()))
            .toList();
    }

    public record SaleSummary(String purchaseId, String postId, String title, String tier, long sellerCents,
            String status, String soldAt, String buyerUserName) { }

    // ---- Buyers ------------------------------------------------------------

    /** The licences on sale and what each costs (public) */
    @GetMapping("/quote/{postId}")
    public SellingService.ListingView quote(@PathVariable String postId) {
        return selling.listing(postId, currentUserOrNull());
    }

    @PostMapping("/checkout/{postId}")
    public Map<String, String> checkout(@PathVariable String postId, @RequestParam String tier) {
        return Map.of("url", selling.checkout(postId, tier, currentUser()));
    }

    // ---- iPhone app: Apple in-app purchase ----------------------------------

    /** Which licences of a post can be bought in the app, and the App Store product for each */
    @GetMapping("/apple/quote/{postId}")
    public List<AppleLicenceService.AppleTier> appleQuote(@PathVariable String postId) {
        return appleLicences.appleTiers(postId, currentUserOrNull());
    }

    /** Before the App Store sheet opens: checks the licence can be bought and returns the purchase's appAccountToken */
    @PostMapping("/apple/offer/{postId}")
    public AppleLicenceService.Offer appleOffer(@PathVariable String postId, @RequestParam String tier) {
        return appleLicences.offer(postId, tier, currentUser());
    }

    public record AppleCompleteRequest(String signedTransaction) { }

    /** After Apple's purchase: verifies the signed transaction and gives the licence */
    @PostMapping("/apple/complete")
    public AppleLicenceService.Completed appleComplete(@RequestBody AppleCompleteRequest body) {
        try {
            return appleLicences.complete(body == null ? null : body.signedTransaction(), currentUser());
        } catch (AppleSubscriptionService.RetryLaterException e) {
            throw new SaleException(HttpStatus.SERVICE_UNAVAILABLE, "Couldn't check your purchase with Apple. Try again in a moment.");
        }
    }

    /** The buyer backed out of checkout: frees an exclusive they were holding */
    @PostMapping("/checkout/{postId}/release")
    public Map<String, Boolean> release(@PathVariable String postId) {
        selling.releaseExclusive(postId, currentUser());
        return Map.of("released", true);
    }

    /** Which of these posts (comma-separated ids, up to 100) you own a licence for */
    @GetMapping("/owned")
    public List<String> owned(@RequestParam String ids) {
        List<String> postIds = Arrays.stream(ids.split(",")).map(String::trim).filter(s -> !s.isEmpty())
            .distinct().limit(100).toList();
        if (postIds.isEmpty()) return List.of();
        return purchases.ownedPostIds(currentUser().getId(), postIds);
    }

    /** The licences and files you have for one post */
    @GetMapping("/owned/{postId}")
    public SellingService.Ownership ownership(@PathVariable String postId) {
        return selling.ownership(postId, currentUser());
    }

    public record PurchaseSummary(String purchaseId, String postId, String title, String tier, long priceCents,
            String status, String purchasedAt, String sellerUserName, List<String> files) { }

    /** Your purchases, newest first */
    @GetMapping("/mine")
    public List<PurchaseSummary> mine(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safeSize = Math.max(1, Math.min(size, 50));
        return purchases.purchasesOf(currentUser().getId(), Math.max(0, page), safeSize).stream()
            .map(PurchaseController::summary).toList();
    }

    private static PurchaseSummary summary(PostPurchase p) {
        List<String> files = new java.util.ArrayList<>();
        if (p.getMp3Key() != null) files.add("MP3");
        if (p.getWavKey() != null) files.add("WAV");
        if (p.getStemsKey() != null) files.add("STEMS");
        return new PurchaseSummary(p.getId(), p.getPostId(), p.getPostTitle(), p.getTier(), p.getPriceCents(),
            p.getStatus(), p.getCreatedAt() == null ? null : p.getCreatedAt().toString(), p.getSellerUserName(), files);
    }

    /** A 5-minute link to one paid file (MP3, WAV or STEMS), for a buyer whose licence includes it or the creator */
    @GetMapping("/download/{postId}")
    public SellingService.DownloadLink download(@PathVariable String postId,
            @RequestParam(defaultValue = "MP3") String file) {
        User user = currentUser();
        SellingService.DownloadLink link = selling.download(postId, file, user);
        try {
            postDownloadService.createDownload(postId, user.getId(), user.getUserName());
            postsService.incrementTotalDownloads(postId);
        } catch (RuntimeException e) {
            // Download stats must never block the buyer's file
            System.err.println("Couldn't record download of " + postId + ": " + e.getMessage());
        }
        return link;
    }

    /** The licence for one purchase, as a PDF (its buyer or seller) */
    @GetMapping("/license/{purchaseId}")
    public ResponseEntity<byte[]> license(@PathVariable String purchaseId) throws IOException {
        PostPurchase p = selling.licenseFor(purchaseId, currentUser());
        byte[] pdf = LicensePdf.render(p);
        String name = SellingService.baseName(p.getPostTitle(), "beat") + " - licence.pdf";
        return ResponseEntity.ok()
            .contentType(MediaType.APPLICATION_PDF)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(name, StandardCharsets.UTF_8).build().toString())
            .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
            .body(pdf);
    }

    public record ReportRequest(String reason, String details) { }

    /** "Not as described": a buyer reporting what they bought */
    @PostMapping("/report/{postId}")
    public Map<String, Boolean> report(@PathVariable String postId, @RequestBody ReportRequest body) {
        reports.report(postId, body == null ? null : body.reason(), body == null ? null : body.details(),
            currentUser());
        return Map.of("reported", true);
    }
}
