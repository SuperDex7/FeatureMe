package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import Feat.FeatureMe.Entity.Block;
import Feat.FeatureMe.Entity.User;

/**
 * Blocking. When A blocks B:
 *  - they stop following each other;
 *  - neither can follow, message, comment on or like the other's posts, or
 *    feature the other (checked here by the services that do those);
 *  - A gets no notifications from B;
 *  - A's apps hide B's posts, comments and messages (from /user/me "blocked").
 */
@Service
public class BlockService {

    /** What the other person is told; doesn't say who blocked whom */
    public static final String REFUSED = "You can't interact with this account.";

    private final MongoTemplate mongoTemplate;
    private final UserRelationService relations;

    public BlockService(MongoTemplate mongoTemplate, UserRelationService relations) {
        this.mongoTemplate = mongoTemplate;
        this.relations = relations;
    }

    public void block(String blocker, String blocked, Instant now) {
        if (blocked == null || blocked.isBlank() || blocked.equals(blocker)) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "You can't block yourself.");
        }
        if (!mongoTemplate.exists(new Query(Criteria.where("userName").is(blocked)), User.class)) {
            throw new SaleException(HttpStatus.NOT_FOUND, "No account with that name.");
        }
        try {
            mongoTemplate.insert(new Block(blocker, blocked, now));
        } catch (DuplicateKeyException e) {
            return; // already blocked
        }
        relations.unfollowIfFollowing(blocker, blocked);
        relations.unfollowIfFollowing(blocked, blocker);
    }

    public void unblock(String blocker, String blocked) {
        mongoTemplate.remove(byPair(blocker, blocked), Block.class);
    }

    /** User names you've blocked, newest first */
    public List<String> blockedBy(String blocker) {
        return mongoTemplate.find(new Query(Criteria.where("blocker").is(blocker))
            .with(Sort.by(Sort.Direction.DESC, "createdAt")), Block.class)
            .stream().map(Block::getBlocked).toList();
    }

    /** Has {@code blocker} blocked {@code other}? */
    public boolean hasBlocked(String blocker, String other) {
        if (blocker == null || other == null) return false;
        return mongoTemplate.exists(byPair(blocker, other), Block.class);
    }

    /** Either one has blocked the other */
    public boolean blockedEitherWay(String a, String b) {
        if (a == null || b == null || a.equals(b)) return false;
        return mongoTemplate.exists(new Query(new Criteria().orOperator(
            Criteria.where("blocker").is(a).and("blocked").is(b),
            Criteria.where("blocker").is(b).and("blocked").is(a))), Block.class);
    }

    /** Throws if either has blocked the other */
    public void requireNotBlocked(String a, String b) {
        if (blockedEitherWay(a, b)) throw new SaleException(HttpStatus.FORBIDDEN, REFUSED);
    }

    /** Throws if {@code userName} and anyone in {@code others} have blocked each other */
    public void requireNotBlockedWithAny(String userName, Collection<String> others) {
        if (userName == null || others == null || others.isEmpty()) return;
        boolean any = mongoTemplate.exists(new Query(new Criteria().orOperator(
            Criteria.where("blocker").is(userName).and("blocked").in(others),
            Criteria.where("blocked").is(userName).and("blocker").in(others))), Block.class);
        if (any) throw new SaleException(HttpStatus.FORBIDDEN, REFUSED);
    }

    /** Account deleted: remove its blocks both ways */
    public void removeAllFor(String userName) {
        mongoTemplate.remove(new Query(new Criteria().orOperator(
            Criteria.where("blocker").is(userName), Criteria.where("blocked").is(userName))), Block.class);
    }

    private static Query byPair(String blocker, String blocked) {
        return new Query(Criteria.where("blocker").is(blocker).and("blocked").is(blocked));
    }
}
