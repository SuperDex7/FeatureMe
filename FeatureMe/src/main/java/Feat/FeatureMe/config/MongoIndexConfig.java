package Feat.FeatureMe.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.index.Index;
import org.springframework.data.mongodb.core.index.IndexOperations;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;

/**
 * MongoDB Index Configuration
 * 
 * This class creates all necessary database indexes for optimal performance.
 * Indexes are created automatically when the application starts.
 * 
 * Critical indexes added:
 * - Compound indexes for complex queries
 * - Text search indexes for full-text search
 * - Sparse indexes for optional fields
 * - No TTL indexes on user content: posts' views, likes, comments, downloads,
 *   messages and demos are kept (see dropDataExpiryIndexes)
 */
@Configuration
@EnableMongoAuditing // Enable @CreatedDate and @LastModifiedDate annotations
@Order(1) // Run early in startup
public class MongoIndexConfig implements CommandLineRunner {

    @Autowired
    private MongoTemplate mongoTemplate;

    @Override
    public void run(String... args) throws Exception {
        createIndexes();
    }

    private void createIndexes() {
        System.out.println("Creating MongoDB indexes for optimal performance...");
        
        // Posts Collection Indexes
        createPostsIndexes();
        
        // User Collection Indexes
        createUserIndexes();
        
        // Post Comments Collection Indexes
        createPostCommentIndexes();
        
        // Post Likes Collection Indexes
        createPostLikeIndexes();
        
        // Post Views Collection Indexes
        createPostViewIndexes();
        
        // Post Downloads Collection Indexes
        createPostDownloadIndexes();
        
        // User Relations Collection Indexes
        createUserRelationIndexes();

        // Phones that get push notifications (PushService)
        createPushTokenIndexes();
        
        // Chat Collections Indexes
        createChatIndexes();
        
        // Demo Collection Indexes
        createDemoIndexes();

        // Signup email verification records
        createEmailVerificationIndexes();

        // Notifications (paged per user, newest first)
        createNotificationIndexes();

        // Paid post purchases
        createPostPurchaseIndexes();

        // Older versions of this class auto-deleted user data; remove those indexes
        dropDataExpiryIndexes();
        
        System.out.println("MongoDB indexes created successfully!");
    }

    private void createPostsIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("posts");
        
        try {
            // Critical compound indexes for common queries
            indexOps.createIndex(new Index().on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("status_time_idx"));
            
            indexOps.createIndex(new Index().on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("totalLikes", org.springframework.data.domain.Sort.Direction.DESC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("status_likes_time_idx"));
            
            // Genre-based queries
            indexOps.createIndex(new Index().on("genre", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("genre_status_time_idx"));
            
            // Price-based queries
            indexOps.createIndex(new Index().on("price", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("price_status_idx"));
            
            // Free download queries
            indexOps.createIndex(new Index().on("freeDownload", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("free_status_time_idx"));
            
            // Features array queries
            indexOps.createIndex(new Index().on("features", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("features_idx"));
            
            // Pending features array queries
            indexOps.createIndex(new Index().on("pendingFeatures", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("pending_features_idx"));
            
            // Text search indexes for title and description
            indexOps.createIndex(new Index().on("title", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("title_text_idx"));
            
            indexOps.createIndex(new Index().on("description", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("description_text_idx"));
            
            // Compound text search index
            indexOps.createIndex(new Index().on("title", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("description", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("title_desc_status_idx"));
            
            // Author-based queries (for user posts)
            indexOps.createIndex(new Index().on("author.$id", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("author_status_time_idx"));
            
            // Performance metrics indexes
            indexOps.createIndex(new Index().on("totalViews", org.springframework.data.domain.Sort.Direction.DESC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("views_time_idx"));
            
            indexOps.createIndex(new Index().on("totalLikes", org.springframework.data.domain.Sort.Direction.DESC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("likes_time_idx"));
            
            indexOps.createIndex(new Index().on("totalComments", org.springframework.data.domain.Sort.Direction.DESC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("comments_time_idx"));
            
            indexOps.createIndex(new Index().on("totalDownloads", org.springframework.data.domain.Sort.Direction.DESC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("downloads_time_idx"));
        } catch (Exception e) {
            System.err.println("Error creating posts indexes: " + e.getMessage());
        }
    }

    private void createUserIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("user");
        
        try {
            // Role-based queries
            indexOps.createIndex(new Index().on("role", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("role_created_idx"));
            
            // Location-based queries
            indexOps.createIndex(new Index().on("location", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("location_idx"));
            
            // Subscription status queries
            indexOps.createIndex(new Index().on("subscriptionStatus", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("subscription_status_idx"));
            
            // Array field indexes for social features (followers/following removed; use relations collection)
            
            // friends index removed
            
            indexOps.createIndex(new Index().on("featuredOn", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("featured_on_idx"));
            
            
            indexOps.createIndex(new Index().on("posts", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("user_posts_idx"));
            
            indexOps.createIndex(new Index().on("chats", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("user_chats_idx"));
            
            // Badge queries
            indexOps.createIndex(new Index().on("badges", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("badges_idx"));
            
            // Demo queries
            indexOps.createIndex(new Index().on("demo", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("demo_idx"));
            
            // Social media queries
            indexOps.createIndex(new Index().on("socialMedia", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("social_media_idx"));
            
            // Bio text search
            indexOps.createIndex(new Index().on("bio", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("bio_text_idx"));
            
            // About text search
            indexOps.createIndex(new Index().on("about", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("about_text_idx"));
            
            // Compound indexes for user search
            indexOps.createIndex(new Index().on("userName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("role", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("username_role_idx"));
            
            indexOps.createIndex(new Index().on("bio", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("role", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("bio_role_idx"));
            
            // Performance indexes
            indexOps.createIndex(new Index().on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("created_at_idx"));
        } catch (Exception e) {
            System.err.println("Error creating user indexes: " + e.getMessage());
        }
    }

    private void createPostCommentIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("post_comments");
        
        try {
            // Compound index for post comments with time sorting
            indexOps.createIndex(new Index().on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("post_time_idx"));
            
            // User comments index
            indexOps.createIndex(new Index().on("userName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("user_time_idx"));
            
            // Compound index for user-post uniqueness (if needed)
            indexOps.createIndex(new Index().on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("userName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("post_user_idx"));
            
        } catch (Exception e) {
            System.err.println("Error creating post comment indexes: " + e.getMessage());
        }
    }

    private void createPostLikeIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("post_likes");
        
        try {
            // Compound index for post likes with time sorting
            indexOps.createIndex(new Index().on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("likedAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("post_liked_time_idx"));
            
            // User likes index
            indexOps.createIndex(new Index().on("userName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("likedAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("user_liked_time_idx"));
            
        } catch (Exception e) {
            System.err.println("Error creating post like indexes: " + e.getMessage());
        }
    }

    private void createPostViewIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("post_views");
        
        try {
            // Compound index for post views with time sorting
            indexOps.createIndex(new Index().on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("lastView", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("post_last_view_idx"));
            
            // User views index
            indexOps.createIndex(new Index().on("userName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("lastView", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("user_last_view_idx"));
            
            // Compound index for user-post uniqueness
            indexOps.createIndex(new Index().on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("userName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .unique()
                                            .named("post_user_unique_idx"));
            
            // View count sorting
            indexOps.createIndex(new Index().on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("viewCount", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("post_view_count_idx"));
            
        } catch (Exception e) {
            System.err.println("Error creating post view indexes: " + e.getMessage());
        }
    }

    private void createPostDownloadIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("post_downloads");
        
        try {
            // Compound index for post downloads with time sorting
            indexOps.createIndex(new Index().on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("downloadedAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("post_download_time_idx"));
            
            // User downloads index
            indexOps.createIndex(new Index().on("userName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("downloadedAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("user_download_time_idx"));
            
        } catch (Exception e) {
            System.err.println("Error creating post download indexes: " + e.getMessage());
        }
    }

    private void createUserRelationIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("user_relations");
        
        try {
            // Additional indexes beyond the ones defined in the entity
            
            // Status-based queries
            indexOps.createIndex(new Index().on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("status_created_idx"));
            
            // Relation type queries
            indexOps.createIndex(new Index().on("relationType", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("type_status_idx"));
            
            // Compound index for follower queries with status
            indexOps.createIndex(new Index().on("followerUserName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("follower_status_created_idx"));
            
            // Compound index for following queries with status
            indexOps.createIndex(new Index().on("followingUserName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("following_status_created_idx"));
            
            // Updated time index for recent changes
            indexOps.createIndex(new Index().on("updatedAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("updated_at_idx"));
        } catch (Exception e) {
            System.err.println("Error creating user relation indexes: " + e.getMessage());
        }
    }

    private void createChatIndexes() {
        try {
            IndexOperations chatIndexOps = mongoTemplate.indexOps("chats");
            
            // Chat participants index
            chatIndexOps.createIndex(new Index().on("participants", org.springframework.data.domain.Sort.Direction.ASC)
                                                .named("participants_idx"));
            
            // Chat creation time
            chatIndexOps.createIndex(new Index().on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                                .named("chat_created_idx"));
            
            // Last message time for sorting
            chatIndexOps.createIndex(new Index().on("lastMessageAt", org.springframework.data.domain.Sort.Direction.DESC)
                                                .named("last_message_idx"));
            
            // Chat messages collection indexes
            IndexOperations messageIndexOps = mongoTemplate.indexOps("chat_messages");
            
            // Chat ID with time sorting
            messageIndexOps.createIndex(new Index().on("chatId", org.springframework.data.domain.Sort.Direction.ASC)
                                                   .on("sentAt", org.springframework.data.domain.Sort.Direction.DESC)
                                                   .named("chat_time_idx"));
            
            // Sender index
            messageIndexOps.createIndex(new Index().on("senderUserName", org.springframework.data.domain.Sort.Direction.ASC)
                                                   .on("sentAt", org.springframework.data.domain.Sort.Direction.DESC)
                                                   .named("sender_time_idx"));
            
        } catch (Exception e) {
            System.err.println("Error creating chat indexes: " + e.getMessage());
        }
    }

    private void createDemoIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("demos");
        
        try {
            // Author-based queries
            indexOps.createIndex(new Index().on("authorUserName", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("demo_author_created_idx"));
            
            // Genre-based queries
            indexOps.createIndex(new Index().on("genre", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("demo_genre_created_idx"));
            
            // Title search
            indexOps.createIndex(new Index().on("title", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("demo_title_idx"));
            
            // Creation time
            indexOps.createIndex(new Index().on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("demo_created_idx"));
            
        } catch (Exception e) {
            System.err.println("Error creating demo indexes: " + e.getMessage());
        }
    }

    /**
     * The unique checkout session index is what makes recording a sale
     * idempotent when Stripe sends the same webhook more than once.
     */
    private void createPostPurchaseIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("post_purchases");
        try {
            indexOps.createIndex(new Index().on("checkoutSessionId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .unique()
                                            .named("purchase_session_idx"));
            indexOps.createIndex(new Index().on("buyerId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("purchase_buyer_post_idx"));
            indexOps.createIndex(new Index().on("buyerId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("purchase_buyer_time_idx"));
            indexOps.createIndex(new Index().on("paymentIntentId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("purchase_payment_idx"));
            indexOps.createIndex(new Index().on("sellerId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("purchase_seller_idx"));
            indexOps.createIndex(new Index().on("shares.userId", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("purchase_share_user_idx"));
            indexOps.createIndex(new Index().on("status", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("createdAt", org.springframework.data.domain.Sort.Direction.ASC)
                                            .named("purchase_status_time_idx"));
        } catch (Exception e) {
            System.err.println("Error creating post purchase indexes: " + e.getMessage());
        }
        try {
            // One "not as described" report per buyer per post
            mongoTemplate.indexOps("purchase_reports").createIndex(new Index()
                .on("reporterId", org.springframework.data.domain.Sort.Direction.ASC)
                .on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                .unique()
                .named("reporter_post_idx"));
        } catch (Exception e) {
            System.err.println("Error creating purchase report indexes: " + e.getMessage());
        }
        try {
            mongoTemplate.indexOps("open_checkouts").createIndex(new Index()
                .on("postId", org.springframework.data.domain.Sort.Direction.ASC)
                .named("checkout_post_idx"));
            mongoTemplate.indexOps("open_checkouts").createIndex(new Index()
                .on("deleteAt", org.springframework.data.domain.Sort.Direction.ASC)
                .expire(0)
                .named("checkout_expiry_idx"));
        } catch (Exception e) {
            System.err.println("Error creating open checkout indexes: " + e.getMessage());
        }
        try {
            mongoTemplate.indexOps("apple_licence_offers").createIndex(new Index()
                .on("deleteAt", org.springframework.data.domain.Sort.Direction.ASC)
                .expire(0)
                .named("offer_expiry_idx"));
            // One record per Apple transaction, however many times the app sends it
            mongoTemplate.indexOps("post_purchases").createIndex(new Index()
                .on("appleTransactionId", org.springframework.data.domain.Sort.Direction.ASC)
                .sparse()
                .named("purchase_apple_transaction_idx"));
        } catch (Exception e) {
            System.err.println("Error creating Apple licence indexes: " + e.getMessage());
        }
        try {
            mongoTemplate.indexOps("seller_terms_acceptances").createIndex(new Index()
                .on("userId", org.springframework.data.domain.Sort.Direction.ASC)
                .on("version", org.springframework.data.domain.Sort.Direction.ASC)
                .unique()
                .named("user_version_idx"));
        } catch (Exception e) {
            System.err.println("Error creating seller terms indexes: " + e.getMessage());
        }
    }

    private void createNotificationIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("notifications");
        try {
            indexOps.createIndex(new Index().on("recipient", org.springframework.data.domain.Sort.Direction.ASC)
                                            .on("time", org.springframework.data.domain.Sort.Direction.DESC)
                                            .named("recipient_time_idx"));
        } catch (Exception e) {
            System.err.println("Error creating notification indexes: " + e.getMessage());
        }
    }

    /**
     * Signup codes: one record per email, removed automatically once deleteAt
     * passes (these are short-lived by design, unlike user content).
     */
    private void createEmailVerificationIndexes() {
        IndexOperations indexOps = mongoTemplate.indexOps("email_verifications");
        try {
            indexOps.createIndex(new Index().on("email", org.springframework.data.domain.Sort.Direction.ASC)
                                            .unique()
                                            .named("email_verification_email_idx"));
            indexOps.createIndex(new Index().on("deleteAt", org.springframework.data.domain.Sort.Direction.ASC)
                                            .expire(0)
                                            .named("email_verification_expiry_idx"));
        } catch (Exception e) {
            System.err.println("Error creating email verification indexes: " + e.getMessage());
        }
    }

    private void createPushTokenIndexes() {
        try {
            mongoTemplate.indexOps("push_tokens").createIndex(
                new Index().on("userName", org.springframework.data.domain.Sort.Direction.ASC).named("push_user_idx"));
        } catch (Exception e) {
            System.err.println("Error creating push_tokens indexes: " + e.getMessage());
        }
        // Sign in with Apple / Google: one account per Apple or Google ID, and unfinished sign-ups expire
        try {
            mongoTemplate.indexOps("user").createIndex(
                new Index().on("appleId", org.springframework.data.domain.Sort.Direction.ASC).unique().sparse().named("apple_id_idx"));
            mongoTemplate.indexOps("user").createIndex(
                new Index().on("googleId", org.springframework.data.domain.Sort.Direction.ASC).unique().sparse().named("google_id_idx"));
            mongoTemplate.indexOps("social_signups").createIndex(
                new Index().on("expireAt", org.springframework.data.domain.Sort.Direction.ASC).expire(0).named("social_signups_ttl"));
        } catch (Exception e) {
            System.err.println("Error creating Sign in with Apple indexes: " + e.getMessage());
        }
        // Push limit counts (PushService.notTooMany) are only needed until their window has passed
        try {
            mongoTemplate.indexOps("push_limits").createIndex(
                new Index().on("expireAt", org.springframework.data.domain.Sort.Direction.ASC).expire(0).named("push_limits_ttl"));
        } catch (Exception e) {
            System.err.println("Error creating push_limits indexes: " + e.getMessage());
        }
    }

    /**
     * Earlier versions created TTL indexes that made MongoDB delete listener
     * records after 6 months, comments after a year and likes after 2 years
     * (plus inactive ones on downloads, messages and demos). Removing them from
     * this class doesn't remove them from the database, so drop them here.
     */
    private void dropDataExpiryIndexes() {
        String[][] legacy = {
            { "post_views", "view_ttl_idx" },
            { "post_comments", "comment_ttl_idx" },
            { "post_likes", "like_ttl_idx" },
            { "post_downloads", "download_ttl_idx" },
            { "chat_messages", "message_ttl_idx" },
            { "demos", "demo_ttl_idx" },
            // Not a TTL: indexed user.likedPosts, which is no longer stored
            { "user", "liked_posts_idx" },
        };
        for (String[] entry : legacy) {
            try {
                IndexOperations indexOps = mongoTemplate.indexOps(entry[0]);
                boolean exists = indexOps.getIndexInfo().stream().anyMatch(info -> entry[1].equals(info.getName()));
                if (exists) {
                    indexOps.dropIndex(entry[1]);
                    System.out.println("Dropped data-expiry index " + entry[1] + " on " + entry[0]);
                }
            } catch (Exception e) {
                System.err.println("Error dropping index " + entry[1] + ": " + e.getMessage());
            }
        }
    }
}
