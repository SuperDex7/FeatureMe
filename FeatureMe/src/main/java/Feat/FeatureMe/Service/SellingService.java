package Feat.FeatureMe.Service;

import java.io.File;
import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.stripe.exception.StripeException;

import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.PostsRepository;

/**
 * Selling posts: creators setting up payouts, putting a price and a file on
 * a post, buyers checking out, and buyers (and the creator) downloading.
 *
 * The purchase itself is only recorded by the Stripe webhook
 * (PostPurchaseService.recordPaid), never by the buyer's browser coming back
 * from checkout.
 */
@Service
public class SellingService {

    static final Set<String> DOWNLOAD_TYPES = Set.of("mp3", "wav", "zip");
    static final long MAX_DOWNLOAD_BYTES = 100L * 1024 * 1024; // matches spring.servlet.multipart.max-file-size
    static final Duration DOWNLOAD_LINK_LIFETIME = Duration.ofMinutes(5);

    private final MongoTemplate mongoTemplate;
    private final PostsRepository postsRepository;
    private final StripeConnectGateway stripe;
    private final SalePricing pricing;
    private final PostPurchaseService purchases;
    private final S3Service s3Service;
    private final String frontendUrl;

    public SellingService(MongoTemplate mongoTemplate, PostsRepository postsRepository, StripeConnectGateway stripe,
            SalePricing pricing, PostPurchaseService purchases, S3Service s3Service,
            @Value("${app.frontend-url:https://featureme.co}") String frontendUrl) {
        this.mongoTemplate = mongoTemplate;
        this.postsRepository = postsRepository;
        this.stripe = stripe;
        this.pricing = pricing;
        this.purchases = purchases;
        this.s3Service = s3Service;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
    }

    // ---- Creators: payouts -------------------------------------------------

    public record SellerStatus(boolean connected, boolean ready, boolean detailsSubmitted, boolean payoutsEnabled,
            long sales, long earnedCents, int platformFeePercent, long minPriceCents, long maxPriceCents) { }

    /** The creator's payout setup, refreshed from Stripe until it's ready */
    public SellerStatus sellerStatus(User user) {
        String account = user.getStripeConnectAccountId();
        boolean ready = user.isSellerReady();
        boolean details = ready;
        boolean payouts = ready;
        if (account != null) {
            try {
                StripeConnectGateway.AccountState state = stripe.accountState(account);
                details = state.detailsSubmitted();
                payouts = state.payoutsEnabled();
                if (state.canReceive() != ready) {
                    setSellerReady(account, state.canReceive());
                    ready = state.canReceive();
                }
            } catch (StripeException e) {
                // Show what we last knew rather than failing the page
                System.err.println("Stripe: couldn't refresh account " + account + ": " + e.getMessage());
            }
        }
        PostPurchaseService.SalesSummary sales = purchases.salesOf(user.getId());
        return new SellerStatus(account != null, ready, details, payouts, sales.sales(), sales.earnedCents(),
            pricing.platformFeePercent(), pricing.minPriceCents(), pricing.maxPriceCents());
    }

    /** Stripe's sign-up page for this creator (creating their account the first time) */
    public String onboardingLink(User user) {
        try {
            String account = user.getStripeConnectAccountId();
            if (account == null) {
                account = stripe.createExpressAccount(user.getEmail(), user.getId(),
                    frontendUrl + "/profile/" + user.getUserName());
                // Only set it if still empty, so two clicks at once can't leave a stray account linked
                boolean saved = mongoTemplate.updateFirst(
                    new Query(Criteria.where("_id").is(user.getId()).and("stripeConnectAccountId").is(null)),
                    new Update().set("stripeConnectAccountId", account).set("sellerReady", false),
                    User.class).getModifiedCount() > 0;
                if (!saved) {
                    User fresh = mongoTemplate.findById(user.getId(), User.class);
                    account = fresh != null ? fresh.getStripeConnectAccountId() : account;
                }
            }
            return stripe.onboardingLink(account, frontendUrl + "/selling?refresh=1", frontendUrl + "/selling?done=1");
        } catch (StripeException e) {
            System.err.println("Stripe: onboarding failed for " + user.getUserName() + ": " + e.getMessage());
            throw new SaleException(HttpStatus.BAD_GATEWAY, "Couldn't reach Stripe. Try again in a minute.");
        }
    }

    /** Link to the creator's Stripe dashboard (payouts, bank account, tax forms) */
    public String dashboardLink(User user) {
        if (user.getStripeConnectAccountId() == null) {
            throw new SaleException(HttpStatus.CONFLICT, "Set up payouts first.");
        }
        try {
            return stripe.dashboardLink(user.getStripeConnectAccountId());
        } catch (StripeException e) {
            System.err.println("Stripe: dashboard link failed for " + user.getUserName() + ": " + e.getMessage());
            throw new SaleException(HttpStatus.CONFLICT, "Finish setting up payouts to open your Stripe dashboard.");
        }
    }

    /** Called from the account.updated webhook */
    public void setSellerReady(String accountId, boolean ready) {
        mongoTemplate.updateFirst(new Query(Criteria.where("stripeConnectAccountId").is(accountId)),
            new Update().set("sellerReady", ready), User.class);
    }

    // ---- Creators: listing a post for sale ---------------------------------

    /**
     * Puts the price and paid file on a new post before it's saved. A price of
     * 0 means a normal free post (any file sent is ignored).
     */
    public void prepareListing(Posts post, double requestedPrice, MultipartFile download, User seller) {
        long cents;
        try {
            cents = pricing.toValidPriceCents(requestedPrice);
        } catch (IllegalArgumentException e) {
            throw new SaleException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        post.setSalePrice(cents);
        if (cents == 0) {
            return;
        }
        requireCanSell(seller);
        attachDownload(post, download);
        post.setFreeDownload(false);
    }

    /** Changes the price of the creator's own post (0 stops selling it); a new file is optional */
    public Posts updateListing(String postId, double requestedPrice, MultipartFile download, User seller) {
        Posts post = ownPost(postId, seller);
        long cents;
        try {
            cents = pricing.toValidPriceCents(requestedPrice);
        } catch (IllegalArgumentException e) {
            throw new SaleException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        Update update = new Update().set("priceCents", cents).set("price", cents / 100.0);
        if (cents > 0) {
            requireCanSell(seller);
            if (download != null && !download.isEmpty()) {
                attachDownload(post, download);
            } else if (post.getDownloadKey() == null) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "Add the file buyers will download.");
            }
            update.set("downloadKey", post.getDownloadKey())
                .set("downloadFileName", post.getDownloadFileName())
                .set("downloadSize", post.getDownloadSize())
                .set("freeDownload", false);
        }
        // Only this post's sale fields change (never a whole-post save)
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(postId)), update, Posts.class);
        return postsRepository.findById(postId).orElse(post);
    }

    private void requireCanSell(User seller) {
        if (seller.getStripeConnectAccountId() == null) {
            throw new SaleException(HttpStatus.CONFLICT, "Set up payouts before selling posts.");
        }
        if (!seller.isSellerReady() && !sellerStatus(seller).ready()) {
            throw new SaleException(HttpStatus.CONFLICT, "Finish setting up payouts with Stripe before selling posts.");
        }
    }

    private void attachDownload(Posts post, MultipartFile download) {
        if (download == null || download.isEmpty()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Add the file buyers will download.");
        }
        String name = cleanFileName(download.getOriginalFilename());
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        if (!DOWNLOAD_TYPES.contains(ext)) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "The download must be an MP3, WAV or ZIP file.");
        }
        if (download.getSize() > MAX_DOWNLOAD_BYTES) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "The download can be up to 100 MB.");
        }
        String key = S3Service.PRIVATE_PREFIX + "downloads/" + UUID.randomUUID() + "." + ext;
        File temp = null;
        try {
            temp = File.createTempFile("paid-download-", "." + ext);
            download.transferTo(temp);
            s3Service.uploadPrivateFile(key, temp.toPath(), temp.length());
        } catch (IOException | RuntimeException e) {
            System.err.println("Paid download upload failed: " + e.getMessage());
            throw new SaleException(HttpStatus.BAD_GATEWAY, "Couldn't upload the download file. Try again.");
        } finally {
            if (temp != null) temp.delete();
        }
        post.setDownloadKey(key);
        post.setDownloadFileName(name);
        post.setDownloadSize(download.getSize());
    }

    static String cleanFileName(String original) {
        String name = original == null ? "" : original.replaceAll(".*[/\\\\]", "");
        name = name.replaceAll("[\\p{Cntrl}\"<>|:*?]", "").trim();
        if (name.isEmpty()) name = "download";
        return name.length() > 120 ? name.substring(name.length() - 120) : name;
    }

    private Posts ownPost(String postId, User user) {
        Posts post = postsRepository.findById(postId)
            .orElseThrow(() -> new SaleException(HttpStatus.NOT_FOUND, "Post not found."));
        if (post.getAuthor() == null || !user.getId().equals(post.getAuthor().getId())) {
            throw new SaleException(HttpStatus.FORBIDDEN, "You can only change your own posts.");
        }
        return post;
    }

    // ---- Buyers ------------------------------------------------------------

    public SalePricing.Quote quote(String postId) {
        Posts post = postsRepository.findById(postId)
            .orElseThrow(() -> new SaleException(HttpStatus.NOT_FOUND, "Post not found."));
        if (!post.isForSale()) {
            throw new SaleException(HttpStatus.CONFLICT, "This post isn't for sale.");
        }
        return pricing.quote(post.getPriceCents());
    }

    /** Starts Stripe Checkout for a post. Returns the URL to send the buyer to. */
    public String checkout(String postId, User buyer) {
        Posts post = postsRepository.findById(postId)
            .orElseThrow(() -> new SaleException(HttpStatus.NOT_FOUND, "Post not found."));
        boolean published = "PUBLISHED".equals(post.getStatus()) || "PARTIALLY_APPROVED".equals(post.getStatus());
        if (!post.isForSale() || !published) {
            throw new SaleException(HttpStatus.CONFLICT, "This post isn't for sale.");
        }
        User seller = post.getAuthor();
        if (seller == null || seller.getStripeConnectAccountId() == null || !seller.isSellerReady()) {
            throw new SaleException(HttpStatus.CONFLICT, "This creator can't take payments right now.");
        }
        if (seller.getId().equals(buyer.getId())) {
            throw new SaleException(HttpStatus.CONFLICT, "This is your own post.");
        }
        if (purchases.paidPurchase(buyer.getId(), postId).isPresent()) {
            throw new SaleException(HttpStatus.CONFLICT, "You already own this.");
        }

        SalePricing.Quote quote = pricing.quote(post.getPriceCents());
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put(PostPurchaseService.KIND, PostPurchaseService.KIND_POST);
        metadata.put("postId", post.getId());
        metadata.put("postTitle", truncate(post.getTitle(), 200));
        metadata.put("downloadKey", post.getDownloadKey());
        metadata.put("downloadFileName", truncate(post.getDownloadFileName(), 200));
        metadata.put("buyerId", buyer.getId());
        metadata.put("buyerUserName", buyer.getUserName());
        metadata.put("sellerId", seller.getId());
        metadata.put("sellerUserName", seller.getUserName());
        metadata.put("sellerAccountId", seller.getStripeConnectAccountId());
        metadata.put("priceCents", Long.toString(quote.priceCents()));
        metadata.put("serviceFeeCents", Long.toString(quote.serviceFeeCents()));
        metadata.put("platformCutCents", Long.toString(quote.platformCutCents()));
        metadata.put("sellerCents", Long.toString(quote.sellerCents()));
        metadata.put("currency", quote.currency());

        String postUrl = frontendUrl + "/post/" + post.getId();
        try {
            return stripe.createPostCheckout(quote, seller.getStripeConnectAccountId(),
                truncate(post.getTitle(), 200), seller.getUserName(), buyer.getEmail(), metadata,
                postUrl + "?purchase=success", postUrl + "?purchase=canceled").url();
        } catch (StripeException e) {
            System.err.println("Stripe: checkout failed for post " + postId + ": " + e.getMessage());
            throw new SaleException(HttpStatus.BAD_GATEWAY, "Couldn't start checkout. Try again in a minute.");
        }
    }

    public record DownloadLink(String url, String fileName) { }

    /**
     * A short-lived link to the paid file, for a buyer who owns the post or
     * for its creator. Buyers get the post's current file, or the one they
     * bought if the post has since been deleted.
     */
    public DownloadLink download(String postId, User user) {
        Posts post = postsRepository.findById(postId).orElse(null);
        String key;
        String name;
        boolean isAuthor = post != null && post.getAuthor() != null && user.getId().equals(post.getAuthor().getId());
        if (isAuthor && post.getDownloadKey() != null) {
            key = post.getDownloadKey();
            name = post.getDownloadFileName();
        } else {
            PostPurchase bought = purchases.paidPurchase(user.getId(), postId)
                .orElseThrow(() -> new SaleException(HttpStatus.FORBIDDEN, "Buy this post to download it."));
            if (post != null && post.getDownloadKey() != null) {
                key = post.getDownloadKey();
                name = post.getDownloadFileName();
            } else {
                key = bought.getDownloadKey();
                name = bought.getDownloadFileName();
            }
        }
        if (key == null) {
            throw new SaleException(HttpStatus.NOT_FOUND, "There's no file to download.");
        }
        return new DownloadLink(s3Service.privateDownloadUrl(key, name, DOWNLOAD_LINK_LIFETIME), name);
    }

    private static String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() > max ? value.substring(0, max) : value;
    }
}
