package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Logins (JWTs) made before an account's password was changed or reset stop working:
 * someone who got into the account is logged out everywhere when the owner changes it.
 * The cutoff is user.sessionsValidFrom; kept in memory (like ModerationGate) so each
 * request is checked without a database read, refreshed every 30 seconds for other
 * servers, and updated at once on this one.
 */
@Component
public class SessionGate {

    private final MongoTemplate mongo;
    /** By email (the login's name) */
    private volatile Map<String, Instant> validFrom = Map.of();

    public SessionGate(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    @Scheduled(initialDelay = 0, fixedDelay = 30_000)
    public void refresh() {
        try {
            Query query = new Query(Criteria.where("sessionsValidFrom").exists(true));
            query.fields().include("email").include("sessionsValidFrom");
            Map<String, Instant> fresh = new ConcurrentHashMap<>();
            for (Document user : mongo.find(query, Document.class, "user")) {
                String email = user.getString("email");
                java.util.Date from = user.getDate("sessionsValidFrom");
                if (email != null && from != null) fresh.put(key(email), from.toInstant());
            }
            validFrom = fresh;
        } catch (RuntimeException e) {
            // Keep the last known list
            System.err.println("Sessions: couldn't refresh: " + e.getMessage());
        }
    }

    /** False for a login issued before the account's cutoff (JWT times are whole seconds) */
    public boolean isCurrent(String email, Instant issuedAt) {
        if (email == null) return true;
        Instant from = validFrom.get(key(email));
        if (from == null) return true;
        return issuedAt != null && !issuedAt.isBefore(from);
    }

    /** Ends every login to this account made before now (call after changing its password) */
    public Instant endOlderSessions(String userId, String email) {
        Instant from = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        mongo.updateFirst(new Query(Criteria.where("_id").is(userId)), new Update().set("sessionsValidFrom", from), "user");
        if (email != null) {
            Map<String, Instant> next = new ConcurrentHashMap<>(validFrom);
            next.put(key(email), from);
            validFrom = next;
        }
        return from;
    }

    private static String key(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
