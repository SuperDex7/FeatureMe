package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Banned and timed-out accounts, kept in memory so every request can be
 * checked without a database read. Logins are JWTs that carry the role from
 * when they were issued, so the database role alone wouldn't stop someone
 * who's already logged in.
 *
 * Refreshed from the database every 30 seconds (so other servers catch up),
 * and updated at once by the admin actions on this server.
 */
@Component
public class ModerationGate {

    /** Why an account is limited; until is null for a ban */
    public record Restriction(boolean banned, Instant until) {
        public boolean active(Instant now) {
            return banned || (until != null && until.isAfter(now));
        }
    }

    private final MongoTemplate mongoTemplate;
    /** By email: the login's name (JWT subject) */
    private volatile Map<String, Restriction> byEmail = Map.of();

    public ModerationGate(MongoTemplate mongoTemplate) {
        this.mongoTemplate = mongoTemplate;
    }

    @Scheduled(initialDelay = 0, fixedDelay = 30_000)
    public void refresh() {
        try {
            Instant now = Instant.now();
            Query query = new Query(new Criteria().orOperator(
                Criteria.where("role").is("BANNED"), Criteria.where("timedOutUntil").gt(now)));
            query.fields().include("email").include("role").include("timedOutUntil");
            Map<String, Restriction> fresh = new ConcurrentHashMap<>();
            for (Document user : mongoTemplate.find(query, Document.class, "user")) {
                String email = user.getString("email");
                if (email == null) continue;
                java.util.Date until = user.getDate("timedOutUntil");
                fresh.put(key(email), new Restriction("BANNED".equals(user.getString("role")),
                    until == null ? null : until.toInstant()));
            }
            byEmail = fresh;
        } catch (RuntimeException e) {
            // Keep the last known list rather than letting everyone through
            System.err.println("Moderation: couldn't refresh restricted accounts: " + e.getMessage());
        }
    }

    /** The restriction on this login right now, or null */
    public Restriction restrictionFor(String email, Instant now) {
        if (email == null) return null;
        Restriction r = byEmail.get(key(email));
        return r != null && r.active(now) ? r : null;
    }

    /** Takes effect on this server at once (others pick it up on their next refresh) */
    public void set(String email, Restriction restriction) {
        if (email == null) return;
        Map<String, Restriction> next = new ConcurrentHashMap<>(byEmail);
        if (restriction == null) next.remove(key(email));
        else next.put(key(email), restriction);
        byEmail = next;
    }

    private static String key(String email) {
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
