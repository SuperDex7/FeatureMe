package Feat.FeatureMe.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.stripe.exception.StripeException;

import Feat.FeatureMe.Dto.NotificationsDTO;
import Feat.FeatureMe.Entity.OpenCheckout;
import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.SaleListing;
import Feat.FeatureMe.Entity.SaleShare;
import Feat.FeatureMe.Entity.SaleSplit;
import Feat.FeatureMe.Entity.SellerTermsAcceptance;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.PostsRepository;
import Feat.FeatureMe.Service.LicenseTier.SaleFile;

/**
 * Selling posts: creators setting up payouts and listing licences, buyers
 * checking out, and buyers (and the creator) downloading.
 *
 * A post for sale has one master upload (WAV or MP3). The server makes the
 * public preview and the MP3 buyers get from it, so the preview is always the
 * song being sold. Purchases are only recorded by the Stripe webhook
 * (recordSale), never by the buyer's browser coming back from checkout.
 */
@Service
public class SellingService {

    static final long MAX_MASTER_BYTES = 150L * 1024 * 1024;
    static final long MAX_STEMS_BYTES = 250L * 1024 * 1024;
    static final double MAX_SONG_SECONDS = 20 * 60;
    static final int PREVIEW_KBPS = 128;
    static final int MP3_KBPS = 320;
    static final Duration DOWNLOAD_LINK_LIFETIME = Duration.ofMinutes(5);
    /** The exclusive stays held a little past the checkout's own expiry */
    static final Duration EXCLUSIVE_HOLD = Duration.ofSeconds(StripeConnectGateway.CHECKOUT_LIFETIME_SECONDS + 120);

    private final MongoTemplate mongoTemplate;
    private final PostsRepository postsRepository;
    private final StripeConnectGateway stripe;
    private final SalePricing pricing;
    private final PostPurchaseService purchases;
    private final S3Service s3Service;
    private final AudioProcessor audio;
    private final NotificationService notificationService;
    private final String frontendUrl;
    private final boolean termsCheckbox;
    /** Everyone's paid this many days after a sale, so a refund for a scam or a bad file usually comes first */
    private final int payoutHoldDays;
    /** In-app (Apple) sales wait longer: Apple pays FeatureMe about a month after the sale */
    private int applePayoutHoldDays = 45;

    @Value("${payments.apple.payout-hold-days:45}")
    void setApplePayoutHoldDays(int days) {
        if (days < 0) throw new IllegalArgumentException("payments.apple.payout-hold-days can't be negative");
        this.applePayoutHoldDays = days;
    }

    public SellingService(MongoTemplate mongoTemplate, PostsRepository postsRepository, StripeConnectGateway stripe,
            SalePricing pricing, PostPurchaseService purchases, S3Service s3Service, AudioProcessor audio,
            NotificationService notificationService,
            @Value("${app.frontend-url:https://featureme.co}") String frontendUrl,
            @Value("${payments.terms-checkbox:false}") boolean termsCheckbox,
            @Value("${payments.payout-hold-days:7}") int payoutHoldDays) {
        if (payoutHoldDays < 0) throw new IllegalArgumentException("payments.payout-hold-days can't be negative");
        this.mongoTemplate = mongoTemplate;
        this.postsRepository = postsRepository;
        this.stripe = stripe;
        this.pricing = pricing;
        this.purchases = purchases;
        this.s3Service = s3Service;
        this.audio = audio;
        this.notificationService = notificationService;
        this.frontendUrl = frontendUrl.replaceAll("/+$", "");
        this.termsCheckbox = termsCheckbox;
        this.payoutHoldDays = payoutHoldDays;
    }

    // ---- Creators: payouts -------------------------------------------------

    public record SellerStatus(boolean connected, boolean ready, boolean detailsSubmitted, boolean payoutsEnabled,
            long sales, long earnedCents, int platformFeePercent, long minPriceCents, long maxPriceCents,
            long payoutDelayDays, boolean termsAccepted, String termsVersion) { }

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
            pricing.platformFeePercent(), pricing.minPriceCents(), pricing.maxPriceCents(),
            payoutHoldDays, hasAcceptedTerms(user), SaleTerms.SELLER_VERSION);
    }

    private boolean hasAcceptedTerms(User user) {
        return mongoTemplate.exists(new Query(Criteria.where("userId").is(user.getId())
            .and("version").is(SaleTerms.SELLER_VERSION)), SellerTermsAcceptance.class);
    }

    /** The creator agreeing to the seller terms. The first time for each version is what's kept. */
    public void acceptSellerTerms(String version, User user) {
        // An old page shows old terms, which isn't agreeing to the current ones
        if (!SaleTerms.SELLER_VERSION.equals(version)) {
            throw new SaleException(HttpStatus.CONFLICT,
                "The seller terms have been updated. Refresh the page and read them again.");
        }
        try {
            mongoTemplate.upsert(
                new Query(Criteria.where("userId").is(user.getId()).and("version").is(version)),
                new Update().setOnInsert("userName", user.getUserName()).setOnInsert("acceptedAt", Instant.now()),
                SellerTermsAcceptance.class);
        } catch (DuplicateKeyException e) {
            // Two clicks at once: the other one recorded it
        }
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
     * What the creator asked for: a price in dollars per licence tier
     * (missing or 0 = not offered), the preview kind (FULL or CLIP), and each
     * featured artist's percent of the author's earnings by user name.
     */
    public record ListingRequest(Map<String, Double> prices, String preview, Map<String, Integer> splits) { }

    /** The audio prepared for a new post for sale; the caller uploads preview publicly and deletes it */
    public record PreparedListing(Path preview) { }

    /**
     * Checks the licences and files for a new post, makes the MP3s from the
     * master, uploads the paid files privately and puts the listing on the
     * post (before it's saved).
     */
    public PreparedListing prepareListing(Posts post, ListingRequest request, MultipartFile master,
            MultipartFile stems, User seller) {
        Map<LicenseTier, Long> prices = validPrices(request == null ? null : request.prices());
        if (prices.isEmpty()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Pick at least one licence to sell.");
        }
        requireCanSell(seller);
        List<SaleSplit> splits = validSplits(request.splits(), post.getFeatures(), seller);
        boolean clip = SaleListing.PREVIEW_CLIP.equalsIgnoreCase(request.preview());

        if (master == null || master.isEmpty()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Add the song you're selling.");
        }
        String masterName = cleanFileName(master.getOriginalFilename());
        String masterExt = extension(masterName);
        if (!masterExt.equals("wav") && !masterExt.equals("mp3")) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "The song must be a WAV or MP3 file.");
        }
        if (master.getSize() > MAX_MASTER_BYTES) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "The song can be up to 150 MB.");
        }
        boolean isWav = masterExt.equals("wav");
        boolean wantsStems = prices.containsKey(LicenseTier.STEMS)
            || (prices.containsKey(LicenseTier.EXCLUSIVE) && stems != null && !stems.isEmpty());
        for (LicenseTier tier : prices.keySet()) {
            if (tier.needsWav() && !isWav) {
                throw new SaleException(HttpStatus.BAD_REQUEST,
                    "The " + tier.displayName() + " includes a WAV, so upload the song as a WAV.");
            }
            if (tier.needsStems() && (stems == null || stems.isEmpty())) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "Add the stems ZIP for the Stems lease.");
            }
        }
        if (wantsStems) {
            if (!extension(cleanFileName(stems.getOriginalFilename())).equals("zip")) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "Stems must be a ZIP file.");
            }
            if (stems.getSize() > MAX_STEMS_BYTES) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "The stems ZIP can be up to 250 MB.");
            }
        }

        List<Path> temps = new ArrayList<>();
        Path preview = null;
        try {
            Path masterFile = temp(temps, "." + masterExt);
            master.transferTo(masterFile);
            AudioProcessor.AudioInfo info = audio.probe(masterFile);
            if (isWav ? !info.isPcm() : !info.isMp3()) {
                throw new SaleException(HttpStatus.BAD_REQUEST, isWav
                    ? "That WAV file isn't standard uncompressed audio. Export it again as a WAV."
                    : "That MP3 file couldn't be read. Export it again as an MP3.");
            }
            if (info.durationSeconds() > MAX_SONG_SECONDS) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "Songs for sale can be up to 20 minutes long.");
            }

            Path stemsFile = null;
            if (wantsStems) {
                stemsFile = temp(temps, ".zip");
                stems.transferTo(stemsFile);
                if (!isZip(stemsFile)) {
                    throw new SaleException(HttpStatus.BAD_REQUEST, "The stems file isn't a valid ZIP.");
                }
            }

            // The MP3 buyers get: made from the WAV, or the uploaded MP3 itself
            Path mp3File = masterFile;
            if (isWav) {
                mp3File = temp(temps, ".mp3");
                audio.toMp3(masterFile, mp3File, MP3_KBPS, 0);
            }
            // The public preview everyone hears, from the same master
            preview = Files.createTempFile("preview-", ".mp3");
            boolean clipIt = clip && info.durationSeconds() > AudioProcessor.CLIP_SECONDS + 5;
            audio.toMp3(masterFile, preview, PREVIEW_KBPS, clipIt ? AudioProcessor.CLIP_SECONDS : 0);

            String base = baseName(post.getTitle(), masterName);
            SaleListing listing = new SaleListing();
            Map<String, Long> stored = new LinkedHashMap<>();
            prices.forEach((tier, cents) -> stored.put(tier.name(), cents));
            listing.setPrices(stored);
            listing.setSplits(splits);
            listing.setPreviewMode(clipIt ? SaleListing.PREVIEW_CLIP : SaleListing.PREVIEW_FULL);
            listing.setMp3Key(uploadPrivate(mp3File, "mp3"));
            listing.setMp3FileName(base + ".mp3");
            if (isWav) {
                listing.setWavKey(uploadPrivate(masterFile, "wav"));
                listing.setWavFileName(base + ".wav");
            }
            if (stemsFile != null) {
                listing.setStemsKey(uploadPrivate(stemsFile, "zip"));
                listing.setStemsFileName(base + " (stems).zip");
            }
            post.setSale(listing);
            post.setFreeDownload(false);
            return new PreparedListing(preview);
        } catch (AudioProcessor.AudioException e) {
            deleteQuietly(preview);
            throw new SaleException(HttpStatus.BAD_REQUEST, e.getMessage());
        } catch (IOException e) {
            deleteQuietly(preview);
            System.err.println("Selling: couldn't store the upload: " + e.getMessage());
            throw new SaleException(HttpStatus.INTERNAL_SERVER_ERROR, "Couldn't process the upload. Try again.");
        } catch (RuntimeException e) {
            deleteQuietly(preview);
            throw e;
        } finally {
            temps.forEach(SellingService::deleteQuietly);
        }
    }

    static final int MAX_SPLITS = 10;

    /** The featured artists' shares, checked: whole percents, only for invited artists, 100% at most in total */
    private List<SaleSplit> validSplits(Map<String, Integer> requested, List<String> features, User seller) {
        List<SaleSplit> splits = new ArrayList<>();
        if (requested == null) return splits;
        int total = 0;
        for (Map.Entry<String, Integer> entry : requested.entrySet()) {
            String name = entry.getKey();
            Integer percent = entry.getValue();
            if (percent == null || percent == 0) continue;
            if (percent < 0 || percent > 100) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "Shares must be between 0% and 100%.");
            }
            if (features == null || !features.contains(name) || name.equals(seller.getUserName())) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "You can only share sales with artists featured on the post.");
            }
            User artist = mongoTemplate.findOne(new Query(Criteria.where("userName").is(name)), User.class);
            if (artist == null) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "Couldn't find " + name + ".");
            }
            total += percent;
            splits.add(new SaleSplit(artist.getId(), artist.getUserName(), percent));
        }
        if (total > 100) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Featured artists' shares can't add up to more than 100%.");
        }
        if (splits.size() > MAX_SPLITS) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "You can share sales with up to " + MAX_SPLITS + " artists.");
        }
        return splits;
    }

    /** The artists with a share, by id */
    private Map<String, User> splitUsers(SaleListing listing) {
        Map<String, User> users = new LinkedHashMap<>();
        if (listing == null || listing.getSplits().isEmpty()) return users;
        List<String> ids = listing.getSplits().stream().map(SaleSplit::getUserId).toList();
        mongoTemplate.find(new Query(Criteria.where("_id").in(ids)), User.class).forEach(u -> users.put(u.getId(), u));
        return users;
    }

    /** Artists with a share who can't be paid yet (or haven't accepted); the post can't be bought until they can */
    private static List<String> waitingFor(SaleListing listing, Map<String, User> users) {
        List<String> waiting = new ArrayList<>();
        for (SaleSplit split : listing.getSplits()) {
            User u = users.get(split.getUserId());
            if (split.getAcceptedAt() == null || u == null || u.getStripeConnectAccountId() == null || !u.isSellerReady()) {
                waiting.add(u == null ? split.getUserName() : u.getUserName());
            }
        }
        return waiting;
    }

    /** The author sees who the post is waiting for; everyone else only that it's waiting */
    private List<String> waitingShownTo(User viewer, Posts post) {
        List<String> waiting = waitingFor(post.getSale(), splitUsers(post.getSale()));
        boolean author = viewer != null && post.getAuthor() != null && viewer.getId().equals(post.getAuthor().getId());
        return waiting.isEmpty() || author ? waiting : List.of("a featured artist");
    }

    /** Everyone's part of one sale, author first; rounding goes to the author */
    private static List<SaleShare> sharesOf(long sellerCents, SaleListing listing, User seller, Map<String, User> users) {
        List<SaleShare> shares = new ArrayList<>();
        long left = sellerCents;
        for (SaleSplit split : listing.getSplits()) {
            long cents = sellerCents * split.getPercent() / 100;
            User u = users.get(split.getUserId());
            shares.add(new SaleShare(u.getId(), u.getUserName(), u.getStripeConnectAccountId(), cents));
            left -= cents;
        }
        shares.add(0, new SaleShare(seller.getId(), seller.getUserName(), seller.getStripeConnectAccountId(), left));
        return shares;
    }

    /** What one licence pays this artist */
    public record TierShare(String tier, String name, long priceCents, long yourCents) { }

    public record MySplit(String postId, int percent, List<TierShare> tiers) { }

    /** This user's own share of these posts' sales (other people's stay private) */
    public List<MySplit> mySplits(List<String> postIds, User user) {
        List<MySplit> result = new ArrayList<>();
        for (Posts post : postsRepository.findAllById(postIds)) {
            SaleListing listing = post.getSale();
            if (listing == null) continue;
            listing.getSplits().stream().filter(s -> user.getId().equals(s.getUserId())).findFirst().ifPresent(split -> {
                List<TierShare> tiers = new ArrayList<>();
                for (LicenseTier tier : LicenseTier.values()) {
                    Long cents = listing.getPrices().get(tier.name());
                    if (cents == null || cents <= 0) continue;
                    tiers.add(new TierShare(tier.name(), tier.displayName(), cents,
                        pricing.quote(cents).sellerCents() * split.getPercent() / 100));
                }
                result.add(new MySplit(post.getId(), split.getPercent(), tiers));
            });
        }
        return result;
    }

    /** Changes which licences are on sale and their prices (files can't change) */
    public Posts updateListing(String postId, Map<String, Double> requestedPrices, User seller) {
        Posts post = ownPost(postId, seller);
        SaleListing listing = post.getSale();
        if (listing == null || listing.getMp3Key() == null) {
            throw new SaleException(HttpStatus.CONFLICT, "This post wasn't uploaded for sale.");
        }
        if (listing.soldExclusively()) {
            throw new SaleException(HttpStatus.CONFLICT, "This post was sold exclusively.");
        }
        if (listing.heldByFeatureMe()) {
            throw new SaleException(HttpStatus.CONFLICT, "FeatureMe took this post off sale. Contact us if you think that's a mistake.");
        }
        Map<LicenseTier, Long> prices = validPrices(requestedPrices);
        for (LicenseTier tier : prices.keySet()) {
            if (tier.needsWav() && listing.getWavKey() == null) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "The " + tier.displayName() + " needs a WAV upload.");
            }
            if (tier.needsStems() && listing.getStemsKey() == null) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "The Stems lease needs a stems upload.");
            }
        }
        if (!prices.isEmpty()) requireCanSell(seller);
        Map<String, Long> stored = new LinkedHashMap<>();
        prices.forEach((tier, cents) -> stored.put(tier.name(), cents));
        listing.setPrices(stored);
        // Only the sale prices change (never a whole-post save)
        boolean changed = mongoTemplate.updateFirst(
            new Query(Criteria.where("_id").is(postId).and("sale.exclusiveBuyerId").is(null)),
            new Update().set("sale.prices", stored).set("price", listing.lowestPriceCents() / 100.0),
            Posts.class).getMatchedCount() > 0;
        if (!changed) {
            throw new SaleException(HttpStatus.CONFLICT, "This post was just sold exclusively.");
        }
        // Nobody can pay for a licence that's no longer on sale
        closeCheckouts(postId, stored.keySet(), null);
        return postsRepository.findById(postId).orElse(post);
    }

    /** One of the creator's posts for sale (or taken off sale), for the Selling page */
    public record OwnListing(String postId, String title, String saleStatus, Map<String, Long> priceCents,
            boolean hasWav, boolean hasStems, int salesCount, List<String> waitingFor) { }

    public List<OwnListing> ownListings(User seller, int page, int size) {
        Object authorId = ObjectId.isValid(seller.getId()) ? new ObjectId(seller.getId()) : seller.getId();
        Query query = new Query(Criteria.where("author.$id").is(authorId).and("sale.mp3Key").ne(null))
            .with(Sort.by(Sort.Direction.DESC, "time")).skip((long) page * size).limit(size);
        return mongoTemplate.find(query, Posts.class).stream()
            .map(p -> new OwnListing(p.getId(), p.getTitle(),
                p.getSale().heldByFeatureMe() ? "HELD" : p.saleStatus() == null ? "OFF_SALE" : p.saleStatus(),
                p.getSale().getPrices(), p.getSale().getWavKey() != null, p.getSale().getStemsKey() != null,
                p.getSalesCount(), waitingFor(p.getSale(), splitUsers(p.getSale()))))
            .toList();
    }

    private Map<LicenseTier, Long> validPrices(Map<String, Double> requested) {
        Map<LicenseTier, Long> prices = new LinkedHashMap<>();
        if (requested == null) return prices;
        for (LicenseTier tier : LicenseTier.values()) {
            Double dollars = requested.entrySet().stream()
                .filter(e -> tier == LicenseTier.parse(e.getKey())).map(Map.Entry::getValue)
                .findFirst().orElse(null);
            if (dollars == null) continue;
            long cents;
            try {
                cents = pricing.toValidPriceCents(dollars);
            } catch (IllegalArgumentException e) {
                throw new SaleException(HttpStatus.BAD_REQUEST, tier.displayName() + ": " + e.getMessage());
            }
            if (cents > 0) prices.put(tier, cents);
        }
        return prices;
    }

    private void requireCanSell(User seller) {
        if (seller.getStripeConnectAccountId() == null) {
            throw new SaleException(HttpStatus.CONFLICT, "Set up payouts before selling posts.");
        }
        if (!seller.isSellerReady() && !sellerStatus(seller).ready()) {
            throw new SaleException(HttpStatus.CONFLICT, "Finish setting up payouts with Stripe before selling posts.");
        }
        if (!hasAcceptedTerms(seller)) {
            throw new SaleException(HttpStatus.CONFLICT, "Agree to the seller terms before selling posts.");
        }
    }

    private String uploadPrivate(Path file, String ext) {
        String key = S3Service.PRIVATE_PREFIX + "downloads/" + UUID.randomUUID() + "." + ext;
        try {
            s3Service.uploadPrivateFile(key, file, Files.size(file));
        } catch (IOException | RuntimeException e) {
            System.err.println("Selling: private upload failed: " + e.getMessage());
            throw new SaleException(HttpStatus.BAD_GATEWAY, "Couldn't upload the files. Try again.");
        }
        return key;
    }

    private static Path temp(List<Path> temps, String suffix) throws IOException {
        Path path = Files.createTempFile("sale-", suffix);
        temps.add(path);
        return path;
    }

    private static boolean isZip(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(4);
            return head.length == 4 && head[0] == 'P' && head[1] == 'K'
                && (head[2] == 3 || head[2] == 5) && (head[3] == 4 || head[3] == 6);
        }
    }

    private static void deleteQuietly(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // temp file
        }
    }

    static String extension(String name) {
        return name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
    }

    /** The name buyers' files get: the post title, or the uploaded file's name */
    public static String baseName(String title, String uploadName) {
        String base = title == null || title.isBlank() ? uploadName.replaceAll("\\.[^.]*$", "") : title;
        base = cleanFileName(base.replaceAll("[/\\\\]", "")).trim();
        if (base.length() > 80) base = base.substring(0, 80).trim();
        return base.isEmpty() ? "track" : base;
    }

    static String cleanFileName(String original) {
        String name = original == null ? "" : original.replaceAll(".*[/\\\\]", "");
        name = name.replaceAll("[\\p{Cntrl}\"<>|:*?]", "").trim();
        if (name.isEmpty()) name = "download";
        return name.length() > 120 ? name.substring(name.length() - 120) : name;
    }

    private Posts ownPost(String postId, User user) {
        Posts post = findPost(postId);
        if (post.getAuthor() == null || !user.getId().equals(post.getAuthor().getId())) {
            throw new SaleException(HttpStatus.FORBIDDEN, "You can only change your own posts.");
        }
        return post;
    }

    private Posts findPost(String postId) {
        return postsRepository.findById(postId)
            .orElseThrow(() -> new SaleException(HttpStatus.NOT_FOUND, "Post not found."));
    }

    // ---- Buyers: what's on sale -------------------------------------------

    public record TierOffer(String tier, String name, long priceCents, long serviceFeeCents, long totalCents,
            long sellerCents, List<String> files, List<String> terms) { }

    public record ListingView(String saleStatus, int salesCount, String previewMode, boolean exclusiveOnHold,
            List<TierOffer> tiers, String currency, List<String> waitingFor) { }

    /** The licences on sale and what each costs (public; buyer may be null) */
    public ListingView listing(String postId, User viewer) {
        Posts post = findPost(postId);
        String status = post.saleStatus();
        if (status == null) {
            throw new SaleException(HttpStatus.CONFLICT, "This post isn't for sale.");
        }
        SaleListing listing = post.getSale();
        String producer = post.getAuthor() == null ? null : post.getAuthor().getUserName();
        List<TierOffer> tiers = new ArrayList<>();
        if (post.isForSale()) {
            for (LicenseTier tier : LicenseTier.values()) {
                Long cents = listing.getPrices().get(tier.name());
                if (cents == null || cents <= 0) continue;
                SalePricing.Quote q = pricing.quote(cents);
                tiers.add(new TierOffer(tier.name(), tier.displayName(), q.priceCents(), q.serviceFeeCents(),
                    q.totalCents(), q.sellerCents(), filesFor(tier, listing).stream().map(Enum::name).toList(),
                    tier.text(producer).getTerms())); // all of them, as they'll be on the licence
            }
        }
        boolean onHold = listing.exclusiveHeldByOther(viewer == null ? null : viewer.getId(), Instant.now());
        return new ListingView(status, post.getSalesCount(), listing.getPreviewMode(), onHold, tiers, "usd",
            post.isForSale() ? waitingShownTo(viewer, post) : List.of());
    }

    /** The files a tier delivers for this listing (exclusive gets whatever was uploaded) */
    static List<SaleFile> filesFor(LicenseTier tier, SaleListing listing) {
        List<SaleFile> files = new ArrayList<>();
        for (SaleFile file : tier.files()) {
            if (file == SaleFile.WAV && listing.getWavKey() == null) continue;
            if (file == SaleFile.STEMS && listing.getStemsKey() == null) continue;
            files.add(file);
        }
        return files;
    }

    // ---- Buyers: checkout ---------------------------------------------------

    /** Starts Stripe Checkout for one licence of a post. Returns the URL to send the buyer to. */
    public String checkout(String postId, String tierName, User buyer) {
        PreparedSale sale = prepareSale(postId, tierName, buyer);
        Posts post = sale.post();
        LicenseTier tier = sale.tier();
        SalePricing.Quote quote = sale.quote();
        Map<String, String> metadata = sale.metadata();
        User seller = sale.seller();
        String termsMessage = null;
        if (termsCheckbox) {
            metadata.put("termsVersion", SaleTerms.BUYER_VERSION);
            termsMessage = "I agree to the " + tier.displayName() + " terms shown on the post and the [buyer terms and "
                + "refund policy](" + frontendUrl + "/buyer-terms).";
        }

        String postUrl = frontendUrl + "/post/" + post.getId();
        StripeConnectGateway.Checkout checkout;
        try {
            checkout = stripe.createPostCheckout(quote,
                truncate(post.getTitle(), 200), tier.displayName(), seller.getUserName(), buyer.getEmail(), metadata,
                postUrl + "?purchase=success&tier=" + tier.name(), postUrl + "?purchase=canceled&tier=" + tier.name(),
                termsMessage);
        } catch (StripeException e) {
            if (tier.exclusive()) clearHold(postId, buyer.getId());
            System.err.println("Stripe: checkout failed for post " + postId + ": " + e.getMessage());
            throw new SaleException(HttpStatus.BAD_GATEWAY, "Couldn't start checkout. Try again in a minute.");
        }
        mongoTemplate.save(new OpenCheckout(checkout.id(), postId, tier.name(), Instant.now().plus(EXCLUSIVE_HOLD)));
        if (tier.exclusive()) {
            mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(postId)
                    .and("sale.exclusiveHoldBuyerId").is(buyer.getId())),
                new Update().set("sale.exclusiveHoldSessionId", checkout.id()), Posts.class);
        }
        return checkout.url();
    }

    /** One licence a buyer may buy now: the post, its price, and the details the sale is recorded with */
    public record PreparedSale(Posts post, LicenseTier tier, SalePricing.Quote quote, User seller,
            Map<String, String> metadata) { }

    /**
     * Every check a sale needs (on sale, creator can be paid, not your own,
     * not already owned), for checkout on the website and in-app purchase.
     * An exclusive is held for this buyer.
     */
    public PreparedSale prepareSale(String postId, String tierName, User buyer) {
        LicenseTier tier = LicenseTier.parse(tierName);
        if (tier == null) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Pick a licence.");
        }
        Posts post = findPost(postId);
        // Posts go live once every featured artist has answered
        boolean published = "PUBLISHED".equals(post.getStatus());
        if (!post.isForSale() || !published) {
            throw new SaleException(HttpStatus.CONFLICT, post.getSale() != null && post.getSale().soldExclusively()
                ? "This beat was sold exclusively." : "This post isn't for sale.");
        }
        SaleListing listing = post.getSale();
        Long cents = listing.getPrices().get(tier.name());
        if (cents == null || cents <= 0) {
            throw new SaleException(HttpStatus.CONFLICT, "That licence isn't on sale.");
        }
        User seller = post.getAuthor();
        if (seller == null || seller.getStripeConnectAccountId() == null || !seller.isSellerReady()) {
            throw new SaleException(HttpStatus.CONFLICT, "This creator can't take payments right now.");
        }
        Map<String, User> splitUsers = splitUsers(listing);
        List<String> waiting = waitingFor(listing, splitUsers);
        if (!waiting.isEmpty()) {
            throw new SaleException(HttpStatus.CONFLICT,
                "This can't be bought yet: a featured artist hasn't finished setting up payouts.");
        }
        if (seller.getId().equals(buyer.getId())) {
            throw new SaleException(HttpStatus.CONFLICT, "This is your own post.");
        }
        Set<LicenseTier> owned = purchases.ownedTiers(buyer.getId(), postId);
        if (owned.stream().anyMatch(t -> t.ordinal() >= tier.ordinal())) {
            throw new SaleException(HttpStatus.CONFLICT, owned.contains(tier)
                ? "You already own this licence." : "You already own a bigger licence for this.");
        }

        if (tier.exclusive()) {
            holdExclusive(post, buyer);
        }

        SalePricing.Quote quote = pricing.quote(cents);
        Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put(PostPurchaseService.KIND, PostPurchaseService.KIND_POST);
        metadata.put("postId", post.getId());
        metadata.put("postTitle", truncate(post.getTitle(), 200));
        metadata.put("tier", tier.name());
        List<SaleFile> files = filesFor(tier, listing);
        if (files.contains(SaleFile.MP3)) {
            metadata.put("mp3Key", listing.getMp3Key());
            metadata.put("mp3FileName", truncate(listing.getMp3FileName(), 200));
        }
        if (files.contains(SaleFile.WAV)) {
            metadata.put("wavKey", listing.getWavKey());
            metadata.put("wavFileName", truncate(listing.getWavFileName(), 200));
        }
        if (files.contains(SaleFile.STEMS)) {
            metadata.put("stemsKey", listing.getStemsKey());
            metadata.put("stemsFileName", truncate(listing.getStemsFileName(), 200));
        }
        metadata.put("buyerId", buyer.getId());
        metadata.put("buyerUserName", buyer.getUserName());
        metadata.put("sellerId", seller.getId());
        metadata.put("sellerUserName", seller.getUserName());
        metadata.put("sellerAccountId", seller.getStripeConnectAccountId());
        metadata.put("priceCents", Long.toString(quote.priceCents()));
        metadata.put("serviceFeeCents", Long.toString(quote.serviceFeeCents()));
        metadata.put("platformCutCents", Long.toString(quote.platformCutCents()));
        List<SaleShare> shares = sharesOf(quote.sellerCents(), listing, seller, splitUsers);
        metadata.put("sellerCents", Long.toString(shares.get(0).getCents()));
        for (int i = 0; i < shares.size(); i++) {
            metadata.put("share" + i, PostPurchaseService.shareMetadata(shares.get(i)));
        }
        metadata.put("currency", quote.currency());
        return new PreparedSale(post, tier, quote, seller, metadata);
    }

    /**
     * Records an in-app purchase Apple has confirmed (see AppleLicenceService).
     * Exclusives aren't sold in the app: Apple doesn't let us refund the
     * loser of a race for one.
     *
     * @return true if this call recorded it
     */
    public boolean recordAppleSale(String transactionId, Map<String, String> metadata, String buyerName,
            Instant paidAt) {
        String id = PostPurchase.APPLE_ID_PREFIX + transactionId;
        boolean recorded = purchases.recordPaid(id, id, metadata, buyerName, false, paidAt);
        if (recorded) {
            Posts post = postsRepository.findById(metadata.get("postId")).orElse(null);
            SaleListing sale = post == null ? null : post.getSale();
            if (sale != null && sale.soldExclusively() && sale.getExclusiveSoldAt() != null
                    && paidAt.isAfter(sale.getExclusiveSoldAt())) {
                // Bought in the moments the exclusive was being sold; Apple only refunds when the buyer asks
                System.err.println("Selling: in-app lease " + id + " of post " + post.getId()
                    + " was paid after the exclusive sold. CHECK BY HAND (the buyer can ask Apple for a refund).");
            }
        }
        return recorded;
    }

    /**
     * Holds the exclusive for this buyer while they check out, so nobody else
     * can buy it at the same time. Atomic: only one buyer can get the hold.
     */
    private void holdExclusive(Posts post, User buyer) {
        Instant now = Instant.now();
        String oldSession = post.getSale().getExclusiveHoldSessionId();
        boolean heldByThisBuyer = buyer.getId().equals(post.getSale().getExclusiveHoldBuyerId());
        Query query = new Query(Criteria.where("_id").is(post.getId()).and("sale.exclusiveBuyerId").is(null)
            .orOperator(
                Criteria.where("sale.exclusiveHoldUntil").is(null),
                Criteria.where("sale.exclusiveHoldUntil").lt(now),
                Criteria.where("sale.exclusiveHoldBuyerId").is(buyer.getId())));
        Update update = new Update()
            .set("sale.exclusiveHoldBuyerId", buyer.getId())
            .set("sale.exclusiveHoldUntil", now.plus(EXCLUSIVE_HOLD))
            .unset("sale.exclusiveHoldSessionId");
        if (mongoTemplate.updateFirst(query, update, Posts.class).getModifiedCount() == 0) {
            throw new SaleException(HttpStatus.CONFLICT,
                "Someone else is checking out the exclusive right now. Try again in about 30 minutes.");
        }
        // Starting again: close the buyer's earlier checkout so they can't pay twice
        if (heldByThisBuyer && oldSession != null) {
            expireQuietly(oldSession);
        }
    }

    /** The buyer backed out of checking out the exclusive: free it for others now */
    public void releaseExclusive(String postId, User buyer) {
        Posts post = findPost(postId);
        SaleListing listing = post.getSale();
        if (listing == null || !buyer.getId().equals(listing.getExclusiveHoldBuyerId())) return;
        if (listing.getExclusiveHoldSessionId() != null) {
            expireQuietly(listing.getExclusiveHoldSessionId());
        }
        clearHold(postId, buyer.getId());
    }

    /** Closes this post's unpaid checkouts, except for tiers still on sale and the one session given */
    private void closeCheckouts(String postId, Set<String> tiersStillOnSale, String exceptSession) {
        for (OpenCheckout open : mongoTemplate.find(new Query(Criteria.where("postId").is(postId)), OpenCheckout.class)) {
            if (tiersStillOnSale.contains(open.getTier()) || open.getSessionId().equals(exceptSession)) continue;
            expireQuietly(open.getSessionId());
        }
    }

    // ---- Admin: taking posts off sale --------------------------------------

    /**
     * Takes a post off sale (ADMIN) or all of an author's (BAN). Prices are
     * kept so it can be undone; unpaid checkouts are closed.
     *
     * @return true if it was on sale and is now held
     */
    public boolean holdListing(String postId, String by) {
        boolean held = mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(postId)
                .and("sale.mp3Key").ne(null).and("sale.heldBy").is(null)),
            new Update().set("sale.heldBy", by), Posts.class).getModifiedCount() > 0;
        if (held) closeCheckouts(postId, Set.of(), null);
        return held;
    }

    /** Puts it back on sale, unless it's held for another reason */
    public boolean releaseListing(String postId, String by) {
        return mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(postId).and("sale.heldBy").is(by)),
            new Update().unset("sale.heldBy"), Posts.class).getModifiedCount() > 0;
    }

    /** Every for-sale post by this author (for a ban) */
    public List<String> listedPostIds(String authorId) {
        Object id = ObjectId.isValid(authorId) ? new ObjectId(authorId) : authorId;
        Query query = new Query(Criteria.where("author.$id").is(id).and("sale.mp3Key").ne(null));
        query.fields().include("_id");
        return mongoTemplate.find(query, Posts.class).stream().map(Posts::getId).toList();
    }

    /**
     * A post was deleted: nobody can pay for it any more, and its paid files
     * go unless a buyer still holds a licence (they keep their downloads).
     * Sales records stay, for buyers' licences and for tax.
     */
    public void postDeleted(Posts post) {
        SaleListing listing = post.getSale();
        if (listing == null) return;
        closeCheckouts(post.getId(), Set.of(), null);
        boolean owned = mongoTemplate.exists(new Query(Criteria.where("postId").is(post.getId())
            .and("status").in(PostPurchase.PAID, PostPurchase.DISPUTED)), PostPurchase.class);
        if (owned) return;
        for (String key : new String[] { listing.getMp3Key(), listing.getWavKey(), listing.getStemsKey() }) {
            if (key == null) continue;
            try {
                s3Service.deleteFile(key);
            } catch (RuntimeException e) {
                System.err.println("Selling: couldn't delete " + key + ": " + e.getMessage());
            }
        }
    }

    private void expireQuietly(String sessionId) {
        try {
            stripe.expireCheckout(sessionId);
        } catch (StripeException e) {
            // Already paid or expired; the webhook handles either
            System.err.println("Stripe: couldn't expire checkout " + sessionId + ": " + e.getMessage());
        }
    }

    private void clearHold(String postId, String buyerId) {
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(postId)
                .and("sale.exclusiveHoldBuyerId").is(buyerId)),
            new Update().unset("sale.exclusiveHoldBuyerId").unset("sale.exclusiveHoldUntil")
                .unset("sale.exclusiveHoldSessionId"), Posts.class);
    }

    // ---- Webhook: payments, refunds, expired checkouts ----------------------

    /**
     * Records a paid checkout (from the webhook). For an exclusive it takes
     * the post off sale and closes everyone else's checkouts. Whoever pays
     * after the exclusive was paid for (for it, or for a lease) is refunded in
     * full; leases paid before it stay.
     *
     * Everyone's paid later, by payDueShares.
     *
     * @param paidAt when Stripe says it was paid (webhooks can arrive late or out of order)
     */
    public boolean recordSale(String sessionId, String paymentIntentId, Map<String, String> metadata,
            String buyerName, boolean termsAccepted, Instant paidAt) {
        boolean recorded = purchases.recordPaid(sessionId, paymentIntentId, metadata, buyerName, termsAccepted,
            paidAt);
        if (recorded) settleExclusive(sessionId, paymentIntentId, metadata, paidAt);
        return recorded;
    }

    /** Takes a sold exclusive off sale, and refunds payments that came after it was sold */
    private void settleExclusive(String sessionId, String paymentIntentId, Map<String, String> metadata,
            Instant paidAt) {
        boolean byTransfers = metadata.get("share0") != null;
        String postId = metadata.get("postId");
        String buyerId = metadata.get("buyerId");
        if (LicenseTier.parse(metadata.get("tier")) != LicenseTier.EXCLUSIVE) {
            Posts post = postsRepository.findById(postId).orElse(null);
            SaleListing sale = post == null ? null : post.getSale();
            if (sale != null && sale.soldExclusively() && sale.getExclusiveSoldAt() != null
                    && paidAt.isAfter(sale.getExclusiveSoldAt())) {
                refundTooLate(paymentIntentId, byTransfers, postId, metadata.get("postTitle"),
                    metadata.get("buyerUserName"), metadata.get("sellerUserName"));
            }
            return;
        }
        boolean sold = mongoTemplate.updateFirst(
            new Query(Criteria.where("_id").is(postId).and("sale.exclusiveBuyerId").is(null)),
            new Update().set("sale.exclusiveBuyerId", buyerId).set("sale.exclusiveSoldAt", paidAt).set("price", 0.0)
                .unset("sale.exclusiveHoldBuyerId").unset("sale.exclusiveHoldUntil")
                .unset("sale.exclusiveHoldSessionId"),
            Posts.class).getModifiedCount() > 0;
        if (!sold) {
            // Should never happen (the hold stops it), but never sell an exclusive twice
            refundTooLate(paymentIntentId, byTransfers, postId, metadata.get("postTitle"), metadata.get("buyerUserName"),
                metadata.get("sellerUserName"));
            return;
        }
        closeCheckouts(postId, Set.of(), sessionId);
        // Leases paid after this but recorded before it (Stripe doesn't promise the order)
        for (PostPurchase late : purchases.leasesPaidAfter(postId, paidAt)) {
            if (late.paidThroughApple()) {
                System.err.println("Selling: in-app lease " + late.getId() + " of post " + postId
                    + " was paid after the exclusive sold. CHECK BY HAND (only Apple can refund it).");
                continue;
            }
            refundTooLate(late.getPaymentIntentId(), late.paidByTransfers(), postId, late.getPostTitle(), late.getBuyerUserName(),
                late.getSellerUserName());
        }
    }

    /** Paid just after someone else bought the exclusive: all their money back */
    private void refundTooLate(String paymentIntentId, boolean byTransfers, String postId, String title, String buyer, String seller) {
        System.err.println("Selling: post " + postId + " was already sold exclusively; refunding " + paymentIntentId);
        try {
            stripe.refundInFull(paymentIntentId, "exclusive_already_sold", byTransfers);
        } catch (StripeException e) {
            System.err.println("Stripe: REFUND NEEDED BY HAND for " + paymentIntentId + ": " + e.getMessage());
            return; // don't tell the buyer they were refunded
        }
        try {
            // Now rather than when the refund webhook comes, so nobody can be paid for it
            recordRefund(paymentIntentId);
        } catch (RuntimeException e) {
            System.err.println("Selling: the refund webhook will finish " + paymentIntentId + ": " + e.getMessage());
        }
        if (buyer != null) {
            notificationService.notify(buyer, postId, seller, "Someone bought the exclusive for '" + title
                + "' just before you. You've been refunded in full.", NotificationsDTO.NotiType.POST, PushService.Kind.SALES);
        }
    }

    /** Pays everyone whose hold is over, and retries anything that couldn't be paid or taken back before */
    public void payDueShares(Instant now) {
        for (PostPurchase due : purchases.sharesDue(now.minus(Duration.ofDays(payoutHoldDays)),
                now.minus(Duration.ofDays(applePayoutHoldDays)))) {
            try {
                payShares(due);
            } catch (RuntimeException e) {
                System.err.println("Selling: paying out sale " + due.getId() + " failed: " + e.getMessage());
            }
        }
        for (PostPurchase refunded : purchases.sharesToTakeBack()) {
            try {
                reverseShares(refunded.getPaymentIntentId());
            } catch (RuntimeException e) {
                System.err.println("Selling: " + e.getMessage());
            }
        }
    }

    private void payShares(PostPurchase due) {
        String paymentIntentId = due.getPaymentIntentId();
        // Read again: it may have been refunded or disputed since it was listed
        PostPurchase p = purchases.findById(due.getId()).orElse(null);
        if (p != null && p.paidByTransfers() && PostPurchase.PAID.equals(p.getStatus())) {
            String charge = null;
            for (SaleShare share : p.getShares()) {
                if (share.getTransferId() != null || share.getCents() <= 0) continue;
                try {
                    // In-app sales have no Stripe charge: they're paid from FeatureMe's Stripe balance
                    if (charge == null && !p.paidThroughApple()) charge = stripe.chargeOf(paymentIntentId);
                    String transfer = stripe.transferShare(paymentIntentId, charge, share.getAccountId(),
                        share.getUserId(), share.getCents(), p.getCurrency(), p.getCreatedAt());
                    purchases.markSharePaid(p.getId(), share.getUserId(), transfer);
                } catch (StripeException e) {
                    System.err.println("Stripe: couldn't pay " + share.getUserName() + " " + share.getCents()
                        + " cents of " + paymentIntentId + " (will try again): " + e.getMessage());
                }
            }
            // Refunded while this was paying out: take back what just went
            PostPurchase now = purchases.findById(p.getId()).orElse(p);
            if (PostPurchase.REFUNDED.equals(now.getStatus())) {
                reverseShares(paymentIntentId);
            }
        }
    }

    /** Takes back everyone's part of a refunded sale (only what's been paid) */
    private void reverseShares(String paymentIntentId) {
        boolean failed = false;
        for (PostPurchase p : purchases.byPaymentIntent(paymentIntentId)) {
            if (!p.paidByTransfers() || !PostPurchase.REFUNDED.equals(p.getStatus())) continue;
            for (SaleShare share : p.getShares()) {
                if (share.getTransferId() == null || share.isReversed()) continue;
                try {
                    stripe.reverseTransfer(share.getTransferId());
                    purchases.markShareReversed(p.getId(), share.getUserId());
                } catch (StripeException e) {
                    failed = true;
                    System.err.println("Stripe: couldn't take back transfer " + share.getTransferId() + " from "
                        + share.getUserName() + " (REVERSE BY HAND if this keeps failing): " + e.getMessage());
                }
            }
        }
        if (failed) {
            throw new IllegalStateException("Some shares of " + paymentIntentId + " weren't taken back; trying again later");
        }
    }

    /** A full refund (or lost dispute): access goes, anything already paid out for it is taken back, and a refunded exclusive goes back on sale */
    public int recordRefund(String paymentIntentId) {
        List<PostPurchase> changed = purchases.markRefunded(paymentIntentId, Instant.now());
        for (PostPurchase p : changed) {
            if (LicenseTier.parse(p.getTier()) != LicenseTier.EXCLUSIVE) continue;
            Posts post = postsRepository.findById(p.getPostId()).orElse(null);
            if (post == null || post.getSale() == null || !p.getBuyerId().equals(post.getSale().getExclusiveBuyerId())) {
                continue;
            }
            // Charged twice and one refunded: they still own it
            if (purchases.ownedTiers(p.getBuyerId(), p.getPostId()).contains(LicenseTier.EXCLUSIVE)) continue;
            mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(p.getPostId())
                    .and("sale.exclusiveBuyerId").is(p.getBuyerId())),
                new Update().unset("sale.exclusiveBuyerId").unset("sale.exclusiveSoldAt").set("price", post.getSale().lowestPriceCents() / 100.0),
                Posts.class);
        }
        reverseShares(paymentIntentId);
        return changed.size();
    }

    /** A checkout ran out of time unpaid: if it held the exclusive, free it */
    public void checkoutExpired(String sessionId, Map<String, String> metadata) {
        if (metadata == null || LicenseTier.parse(metadata.get("tier")) != LicenseTier.EXCLUSIVE) return;
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(metadata.get("postId"))
                .and("sale.exclusiveHoldSessionId").is(sessionId)),
            new Update().unset("sale.exclusiveHoldBuyerId").unset("sale.exclusiveHoldUntil")
                .unset("sale.exclusiveHoldSessionId"), Posts.class);
    }

    // ---- Buyers: what they own, downloads -----------------------------------

    public record Ownership(boolean author, List<String> tiers, List<String> files) { }

    /** Which licences and files this user has for the post */
    public Ownership ownership(String postId, User user) {
        Posts post = postsRepository.findById(postId).orElse(null);
        if (post != null && post.getAuthor() != null && user.getId().equals(post.getAuthor().getId())) {
            List<String> files = post.getSale() == null ? List.of()
                : filesFor(LicenseTier.EXCLUSIVE, post.getSale()).stream().map(Enum::name).toList();
            return new Ownership(true, List.of(), files);
        }
        Set<LicenseTier> tiers = EnumSet.noneOf(LicenseTier.class);
        Set<SaleFile> files = EnumSet.noneOf(SaleFile.class);
        for (PostPurchase p : purchases.paidPurchases(user.getId(), postId)) {
            LicenseTier tier = LicenseTier.parse(p.getTier());
            if (tier != null) tiers.add(tier);
            if (p.getMp3Key() != null) files.add(SaleFile.MP3);
            if (p.getWavKey() != null) files.add(SaleFile.WAV);
            if (p.getStemsKey() != null) files.add(SaleFile.STEMS);
        }
        return new Ownership(false, tiers.stream().map(Enum::name).toList(), files.stream().map(Enum::name).toList());
    }

    public record DownloadLink(String url, String fileName) { }

    /**
     * A short-lived link to one paid file, for its creator or a buyer whose
     * licence includes it. Buyers get the file as it was when they bought it.
     */
    public DownloadLink download(String postId, String fileName, User user) {
        SaleFile file;
        try {
            file = fileName == null ? SaleFile.MP3 : SaleFile.valueOf(fileName.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Unknown file.");
        }
        Posts post = postsRepository.findById(postId).orElse(null);
        String key = null;
        String name = null;
        boolean isAuthor = post != null && post.getAuthor() != null && user.getId().equals(post.getAuthor().getId());
        if (isAuthor && post.getSale() != null) {
            SaleListing s = post.getSale();
            switch (file) {
                case MP3 -> { key = s.getMp3Key(); name = s.getMp3FileName(); }
                case WAV -> { key = s.getWavKey(); name = s.getWavFileName(); }
                case STEMS -> { key = s.getStemsKey(); name = s.getStemsFileName(); }
            }
        } else {
            List<PostPurchase> bought = purchases.paidPurchases(user.getId(), postId);
            if (bought.isEmpty()) {
                throw new SaleException(HttpStatus.FORBIDDEN, "Buy a licence to download this.");
            }
            for (PostPurchase p : bought) {
                switch (file) {
                    case MP3 -> { key = p.getMp3Key(); name = p.getMp3FileName(); }
                    case WAV -> { key = p.getWavKey(); name = p.getWavFileName(); }
                    case STEMS -> { key = p.getStemsKey(); name = p.getStemsFileName(); }
                }
                if (key != null) break;
            }
            if (key == null) {
                throw new SaleException(HttpStatus.FORBIDDEN, "Your licence doesn't include that file.");
            }
        }
        if (key == null) {
            throw new SaleException(HttpStatus.NOT_FOUND, "There's no file to download.");
        }
        return new DownloadLink(s3Service.privateDownloadUrl(key, name, DOWNLOAD_LINK_LIFETIME), name);
    }

    /**
     * A purchase whose licence this user may see: its buyer (while it's paid),
     * or anyone paid from it (the author and featured artists with a share),
     * who also see refunded and disputed ones, marked as such on the PDF.
     */
    public PostPurchase licenseFor(String purchaseId, User user) {
        PostPurchase p = purchases.findById(purchaseId)
            .orElseThrow(() -> new SaleException(HttpStatus.NOT_FOUND, "Licence not found."));
        if (user.getId().equals(p.getSellerId())) return p;
        if (p.getShares() != null && p.getShares().stream().anyMatch(s -> user.getId().equals(s.getUserId()))) return p;
        if (!user.getId().equals(p.getBuyerId())) {
            throw new SaleException(HttpStatus.NOT_FOUND, "Licence not found.");
        }
        if (!PostPurchase.PAID.equals(p.getStatus())) {
            throw new SaleException(HttpStatus.FORBIDDEN, PostPurchase.REFUNDED.equals(p.getStatus())
                ? "This purchase was refunded, so the licence no longer applies."
                : "This licence is on hold while a payment dispute is open.");
        }
        return p;
    }

    private static String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() > max ? value.substring(0, max) : value;
    }
}
