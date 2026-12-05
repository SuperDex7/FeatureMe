package Feat.FeatureMe.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import Feat.FeatureMe.Entity.AdminAction;
import Feat.FeatureMe.Entity.PostPurchase;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.User;

/**
 * Admin moderation: timing out and banning accounts, taking posts off sale
 * and deleting them, each written to admin_actions. Timeouts, bans and
 * holds can be undone; deleting a post can't.
 */
@Service
public class ModerationService {

    /** How long a timeout lasts */
    public enum TimeoutLength {
        HOUR(Duration.ofHours(1)), DAY(Duration.ofDays(1)), WEEK(Duration.ofDays(7)), MONTH(Duration.ofDays(30));

        final Duration duration;

        TimeoutLength(Duration duration) {
            this.duration = duration;
        }
    }

    static final String HELD_BY_ADMIN = "ADMIN";
    static final String HELD_BY_BAN = "BAN";
    private static final Pattern POST_ID = Pattern.compile("([a-f0-9]{24})");

    private final MongoTemplate mongoTemplate;
    private final SellingService selling;
    private final PostsService posts;
    private final ModerationGate gate;
    private final AdminAccess access;
    private final S3Service s3;

    public ModerationService(MongoTemplate mongoTemplate, SellingService selling, PostsService posts,
            ModerationGate gate, AdminAccess access, S3Service s3) {
        this.s3 = s3;
        this.mongoTemplate = mongoTemplate;
        this.selling = selling;
        this.posts = posts;
        this.gate = gate;
        this.access = access;
    }

    // ---- Finding people ----------------------------------------------------

    public record UserSummary(String id, String userName, String email, String profilePic, String status) { }

    /** By email (exact) or user name (starting with), at most 10 */
    public List<UserSummary> searchUsers(String q, Instant now) {
        String text = q == null ? "" : q.trim();
        if (text.isEmpty() || text.equals("@")) return List.of();
        Criteria match = text.contains("@")
            ? Criteria.where("email").regex("^" + Pattern.quote(text) + "$", "i")
            : Criteria.where("userName").regex("^" + Pattern.quote(text.replaceFirst("^@", "")), "i");
        Query query = new Query(match).limit(20).with(Sort.by("userName"));
        return mongoTemplate.find(query, User.class).stream()
            .map(u -> new UserSummary(u.getId(), u.getUserName(), u.getEmail(), u.getProfilePic(), status(u, now)))
            .toList();
    }

    public record UserView(String id, String userName, String email, String profilePic, String role, String status,
            String joined, int followers, int posts, long listedPosts, long sales, long purchases,
            String timedOutUntil, String timeoutReason, String bannedAt, String banReason, boolean admin,
            List<AdminAction> history) { }

    public UserView user(String userId, Instant now) {
        User u = find(userId);
        Object authorId = ObjectId.isValid(u.getId()) ? new ObjectId(u.getId()) : u.getId();
        long listed = mongoTemplate.count(new Query(Criteria.where("author.$id").is(authorId).and("sale.mp3Key").ne(null)), Posts.class);
        long sales = mongoTemplate.count(new Query(new Criteria().orOperator(Criteria.where("sellerId").is(u.getId()),
            Criteria.where("shares.userId").is(u.getId())).and("status").is(PostPurchase.PAID)), PostPurchase.class);
        long bought = mongoTemplate.count(new Query(Criteria.where("buyerId").is(u.getId())), PostPurchase.class);
        boolean timedOut = u.getTimedOutUntil() != null && u.getTimedOutUntil().isAfter(now);
        return new UserView(u.getId(), u.getUserName(), u.getEmail(), u.getProfilePic(), u.getRole(), status(u, now),
            text(u.getCreatedAt()), u.getFollowersCount(), u.getPosts() == null ? 0 : u.getPosts().size(), listed,
            sales, bought, timedOut ? text(u.getTimedOutUntil()) : null, timedOut ? u.getTimeoutReason() : null,
            text(u.getBannedAt()), u.getBanReason(), access.isAdmin(u), history(u.getId(), 10));
    }

    /** ACTIVE, TIMED_OUT or BANNED */
    static String status(User u, Instant now) {
        if ("BANNED".equals(u.getRole())) return "BANNED";
        if (u.getTimedOutUntil() != null && u.getTimedOutUntil().isAfter(now)) return "TIMED_OUT";
        return "ACTIVE";
    }

    // ---- Timeouts and bans ---------------------------------------------------

    public void timeOut(String userId, String length, String reason, User admin, Instant now) {
        TimeoutLength how;
        try {
            how = TimeoutLength.valueOf(String.valueOf(length));
        } catch (IllegalArgumentException e) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Choose how long.");
        }
        User u = target(userId, admin);
        if ("BANNED".equals(u.getRole())) throw new SaleException(HttpStatus.CONFLICT, "This account is banned.");
        Instant until = now.plus(how.duration);
        String why = clean(reason);
        mongoTemplate.updateFirst(byId(u.getId()), new Update().set("timedOutUntil", until).set("timeoutReason", why), User.class);
        gate.set(u.getEmail(), new ModerationGate.Restriction(false, until));
        log("TIMEOUT", "USER", u.getId(), u.getUserName(), why, "until " + until, admin, now);
    }

    public void endTimeout(String userId, User admin, Instant now) {
        User u = find(userId);
        if (u.getTimedOutUntil() == null || !u.getTimedOutUntil().isAfter(now)) {
            throw new SaleException(HttpStatus.CONFLICT, "This account isn't timed out.");
        }
        mongoTemplate.updateFirst(byId(u.getId()), new Update().unset("timedOutUntil").unset("timeoutReason"), User.class);
        if (!"BANNED".equals(u.getRole())) gate.set(u.getEmail(), null);
        log("TIMEOUT_ENDED", "USER", u.getId(), u.getUserName(), null, null, admin, now);
    }

    /** Locks the account and takes their posts off sale (undone by unban) */
    public int ban(String userId, String reason, User admin, Instant now) {
        User u = target(userId, admin);
        String why = clean(reason);
        long changed = mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(u.getId()).and("role").ne("BANNED")),
            new Update().set("role", "BANNED").set("roleBeforeBan", u.getRole() == null ? "USER" : u.getRole())
                .set("banReason", why).set("bannedAt", now), User.class).getModifiedCount();
        if (changed == 0) throw new SaleException(HttpStatus.CONFLICT, "This account is already banned.");
        gate.set(u.getEmail(), new ModerationGate.Restriction(true, null));
        int held = 0;
        for (String postId : selling.listedPostIds(u.getId())) {
            if (selling.holdListing(postId, HELD_BY_BAN)) held++;
        }
        log("BAN", "USER", u.getId(), u.getUserName(), why, held == 0 ? null : held + " posts taken off sale", admin, now);
        return held;
    }

    public void unban(String userId, User admin, Instant now) {
        User u = find(userId);
        if (!"BANNED".equals(u.getRole())) throw new SaleException(HttpStatus.CONFLICT, "This account isn't banned.");
        String role = roleAfterBan(u);
        mongoTemplate.updateFirst(new Query(Criteria.where("_id").is(u.getId()).and("role").is("BANNED")),
            new Update().set("role", role).unset("roleBeforeBan").unset("banReason").unset("bannedAt"), User.class);
        boolean timedOut = u.getTimedOutUntil() != null && u.getTimedOutUntil().isAfter(now);
        gate.set(u.getEmail(), timedOut ? new ModerationGate.Restriction(false, u.getTimedOutUntil()) : null);
        int released = 0;
        for (String postId : selling.listedPostIds(u.getId())) {
            if (selling.releaseListing(postId, HELD_BY_BAN)) released++;
        }
        log("UNBAN", "USER", u.getId(), u.getUserName(), null,
            released == 0 ? null : released + " posts back on sale", admin, now);
    }

    /** Plus comes back only if it's still paid for (or was given by hand) */
    static String roleAfterBan(User u) {
        String before = u.getRoleBeforeBan() == null ? "USER" : u.getRoleBeforeBan();
        if (!"USERPLUS".equals(before)) return "BANNED".equals(before) ? "USER" : before;
        String stripe = u.getSubscriptionStatus();
        String apple = u.getAppleSubscriptionStatus();
        if (stripe == null && apple == null) return "USERPLUS";
        boolean paid = (stripe != null && SubscriptionAccess.Store.STRIPE.plusStatuses.contains(stripe))
            || (apple != null && SubscriptionAccess.Store.APPLE.plusStatuses.contains(apple));
        return paid ? "USERPLUS" : "USER";
    }

    // ---- Posts -------------------------------------------------------------

    public record PostView(String id, String title, String authorId, String authorUserName, String status,
            String postedAt, String saleStatus, String heldBy, int salesCount, List<AdminAction> history) { }

    /** A post by its id or a link to it */
    public PostView post(String idOrLink) {
        Matcher m = POST_ID.matcher(idOrLink == null ? "" : idOrLink.toLowerCase(Locale.ROOT));
        if (!m.find()) throw new SaleException(HttpStatus.BAD_REQUEST, "Paste a post link or id.");
        Posts p = mongoTemplate.findById(m.group(1), Posts.class);
        if (p == null) throw new SaleException(HttpStatus.NOT_FOUND, "No post with that id.");
        User author = p.getAuthor();
        String sale = p.getSale() == null || p.getSale().getMp3Key() == null ? null
            : p.getSale().heldByFeatureMe() ? "HELD" : p.saleStatus() == null ? "OFF_SALE" : p.saleStatus();
        return new PostView(p.getId(), p.getTitle(), author == null ? null : author.getId(),
            author == null ? null : author.getUserName(), p.getStatus(), text(p.getTime()), sale,
            p.getSale() == null ? null : p.getSale().getHeldBy(), p.getSalesCount(), history(p.getId(), 10));
    }

    public void holdPost(String postId, String reason, User admin, Instant now) {
        PostView p = post(postId);
        if (!selling.holdListing(p.id(), HELD_BY_ADMIN)) {
            throw new SaleException(HttpStatus.CONFLICT, "HELD".equals(p.saleStatus())
                ? "It's already off sale." : "This post isn't for sale.");
        }
        log("HOLD_POST", "POST", p.id(), p.title(), clean(reason), "by @" + p.authorUserName(), admin, now);
    }

    public void releasePost(String postId, User admin, Instant now) {
        PostView p = post(postId);
        if (!selling.releaseListing(p.id(), HELD_BY_ADMIN)) {
            throw new SaleException(HttpStatus.CONFLICT, HELD_BY_BAN.equals(p.heldBy())
                ? "Its author is banned. Unban them to put it back on sale." : "This post isn't held.");
        }
        log("RELEASE_POST", "POST", p.id(), p.title(), null, "by @" + p.authorUserName(), admin, now);
    }

    /** For good: buyers keep their files and licences (see PostsService.deletePost) */
    public void deletePost(String postId, String reason, User admin, Instant now) {
        PostView p = post(postId);
        posts.deletePost(p.id());
        log("DELETE_POST", "POST", p.id(), p.title(), clean(reason), "by @" + p.authorUserName(), admin, now);
    }

    // ---- Comments and pictures -------------------------------------------------

    public void deleteComment(String commentId, String reason, User admin, Instant now) {
        Feat.FeatureMe.Entity.PostComment deleted = posts.deleteCommentAsAdmin(commentId);
        if (deleted == null) throw new SaleException(HttpStatus.NOT_FOUND, "That comment was already deleted.");
        String text = deleted.getComment() == null ? "" : deleted.getComment();
        log("DELETE_COMMENT", "COMMENT", deleted.getId(), "@" + deleted.getUserName(), clean(reason),
            "\"" + (text.length() > 80 ? text.substring(0, 80) + "…" : text) + "\" on post " + deleted.getPostId(), admin, now);
    }

    /** Takes down a profile picture or banner (they go back to the default) */
    public void removeImage(String userId, String which, String reason, User admin, Instant now) {
        if (!"profilePic".equals(which) && !"banner".equals(which)) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Choose the picture or the banner.");
        }
        User u = find(userId);
        String url = "profilePic".equals(which) ? u.getProfilePic() : u.getBanner();
        if (url == null || url.isBlank()) throw new SaleException(HttpStatus.CONFLICT, "There's nothing to remove.");
        mongoTemplate.updateFirst(byId(u.getId()), new Update().set(which, ""), User.class);
        if (url.contains("amazonaws.com")) {
            try {
                String key = s3.extractKeyFromUrl(url);
                if (key != null) s3.deleteFile(key);
            } catch (RuntimeException e) {
                System.err.println("Admin: couldn't delete " + url + ": " + e.getMessage());
            }
        }
        log("profilePic".equals(which) ? "REMOVE_PICTURE" : "REMOVE_BANNER", "USER", u.getId(), u.getUserName(),
            clean(reason), null, admin, now);
    }

    // ---- Log and numbers ------------------------------------------------------

    public List<AdminAction> recentActions(int limit) {
        return mongoTemplate.find(new Query().with(Sort.by(Sort.Direction.DESC, "at")).limit(limit), AdminAction.class);
    }

    private List<AdminAction> history(String targetId, int limit) {
        return mongoTemplate.find(new Query(Criteria.where("targetId").is(targetId))
            .with(Sort.by(Sort.Direction.DESC, "at")).limit(limit), AdminAction.class);
    }

    public record Week(long thisWeek, long lastWeek) { }

    public record Numbers(long users, Week newUsers, long posts, Week newPosts, Week sales, long banned, long timedOut) { }

    public Numbers numbers(Instant now) {
        Instant weekAgo = now.minus(Duration.ofDays(7));
        Instant twoWeeksAgo = now.minus(Duration.ofDays(14));
        return new Numbers(
            mongoTemplate.count(new Query(), User.class),
            week(User.class, "createdAt", weekAgo, twoWeeksAgo, null),
            mongoTemplate.count(new Query(), Posts.class),
            week(Posts.class, "time", weekAgo, twoWeeksAgo, null),
            week(PostPurchase.class, "createdAt", weekAgo, twoWeeksAgo,
                Criteria.where("status").in(PostPurchase.PAID, PostPurchase.DISPUTED)),
            mongoTemplate.count(new Query(Criteria.where("role").is("BANNED")), User.class),
            mongoTemplate.count(new Query(Criteria.where("timedOutUntil").gt(now)), User.class));
    }

    private Week week(Class<?> type, String field, Instant weekAgo, Instant twoWeeksAgo, Criteria also) {
        Query thisWeek = new Query(Criteria.where(field).gte(weekAgo));
        Query lastWeek = new Query(Criteria.where(field).gte(twoWeeksAgo).lt(weekAgo));
        if (also != null) {
            thisWeek.addCriteria(also);
            lastWeek.addCriteria(also);
        }
        return new Week(mongoTemplate.count(thisWeek, type), mongoTemplate.count(lastWeek, type));
    }

    // ---- Helpers -------------------------------------------------------------

    private User find(String userId) {
        User u = userId == null ? null : mongoTemplate.findById(userId, User.class);
        if (u == null) throw new SaleException(HttpStatus.NOT_FOUND, "User not found.");
        return u;
    }

    /** Someone an admin may act on: not themselves, not another admin */
    private User target(String userId, User admin) {
        User u = find(userId);
        if (u.getId().equals(admin.getId())) throw new SaleException(HttpStatus.BAD_REQUEST, "That's you.");
        if (access.isAdmin(u)) throw new SaleException(HttpStatus.BAD_REQUEST, "Admins can't be timed out or banned here.");
        return u;
    }

    private static Query byId(String id) {
        return new Query(Criteria.where("_id").is(id));
    }

    private void log(String action, String type, String id, String name, String reason, String detail, User admin, Instant now) {
        mongoTemplate.insert(new AdminAction(action, type, id, name, reason, detail, admin.getUserName(), now));
        System.out.println("Admin: @" + admin.getUserName() + " " + action + " " + type + " " + id + (detail == null ? "" : " (" + detail + ")"));
    }

    private static String clean(String reason) {
        String text = reason == null ? "" : reason.strip();
        return text.length() > 500 ? text.substring(0, 500) : text;
    }

    private static String text(Instant time) {
        return time == null ? null : time.toString();
    }
}
