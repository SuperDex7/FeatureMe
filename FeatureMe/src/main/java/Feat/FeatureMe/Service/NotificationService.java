package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import Feat.FeatureMe.Dto.NotificationsDTO;
import Feat.FeatureMe.Entity.Notification;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.NotificationRepository;
import Feat.FeatureMe.Repository.UserRepository;

/**
 * All notifications go through here. They're stored in their own collection
 * (see Notification) instead of a list inside each User, which capped them at
 * 30 and rewrote the whole user document for every like or comment.
 */
@Service
public class NotificationService implements ApplicationRunner {

    /** How many the old user-embedded endpoints and /user/me still return */
    public static final int RECENT_LIMIT = 30;
    public static final int MAX_PAGE_SIZE = 50;

    private final NotificationRepository repository;
    private final UserRepository userRepository;
    private final MongoTemplate mongoTemplate;
    private LiveUpdates live;

    /** Optional so tests (and anything without WebSockets) work without it */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setLiveUpdates(LiveUpdates live) {
        this.live = live;
    }

    private PushService push;

    /** Optional so tests work without it */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setPush(PushService push) {
        this.push = push;
    }

    private void changed(String recipient) {
        if (live != null) live.notificationsChanged(recipient);
    }

    public NotificationService(NotificationRepository repository, UserRepository userRepository, MongoTemplate mongoTemplate) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.mongoTemplate = mongoTemplate;
    }

    /** A notification in the app only, with no phone push (e.g. "You approved ...", things they did themselves) */
    public void notify(String recipient, String refId, String actor, String text, NotificationsDTO.NotiType type) {
        notify(recipient, refId, actor, text, type, null, null);
    }

    /** A notification that is also pushed to their phone, if they get this kind of push */
    public void notify(String recipient, String refId, String actor, String text, NotificationsDTO.NotiType type,
            PushService.Kind push) {
        notify(recipient, refId, actor, text, type, push, null);
    }

    /**
     * @param pushUrl the app screen the push opens; null for the one the notification list opens
     */
    public void notify(String recipient, String refId, String actor, String text, NotificationsDTO.NotiType type,
            PushService.Kind pushKind, String pushUrl) {
        if (recipient == null || recipient.isBlank()) return;
        // Nothing from someone you've blocked (see BlockService; queried here
        // directly because BlockService itself depends on notifications)
        if (actor != null && mongoTemplate.exists(new org.springframework.data.mongodb.core.query.Query(
                org.springframework.data.mongodb.core.query.Criteria.where("blocker").is(recipient).and("blocked").is(actor)),
                "blocks")) {
            return;
        }
        Instant now = Instant.now();
        if (isRepeat(recipient, refId, actor, text, pushKind, now)) return;
        Notification saved = repository.save(new Notification(recipient, refId, actor, text, now, type));
        if (live != null && saved != null) live.notification(recipient, saved.toDTO());
        if (push != null && pushKind != null && !recipient.equals(actor)) {
            boolean fromFeatureMe = actor == null || actor.isBlank() || "System".equals(actor);
            push.send(recipient, pushKind, fromFeatureMe ? null : actor, refId, fromFeatureMe ? "FeatureMe" : actor, text,
                pushUrl != null ? pushUrl : screenFor(refId, actor, type));
        }
    }

    /**
     * The same like, follow or download from the same person in the last day
     * is already in their list (e.g. downloading a track five times): don't
     * add it again. Comments and everything else are always new.
     */
    private boolean isRepeat(String recipient, String refId, String actor, String text, PushService.Kind kind, Instant now) {
        if (kind != PushService.Kind.LIKES && kind != PushService.Kind.FOLLOWS && kind != PushService.Kind.DOWNLOADS) return false;
        if (actor == null || actor.isBlank()) return false;
        Criteria same = Criteria.where("recipient").is(recipient).and("actor").is(actor).and("text").is(text)
            .and("time").gte(now.minus(PushService.REPEAT_WINDOW));
        if (refId != null) same = same.and("refId").is(refId);
        return mongoTemplate.exists(new Query(same), Notification.class);
    }

    /** The app screen a notification opens (same as the app's notification list) */
    static String screenFor(String refId, String actor, NotificationsDTO.NotiType type) {
        String enc = refId == null ? null : java.net.URLEncoder.encode(refId, java.nio.charset.StandardCharsets.UTF_8);
        if (type == NotificationsDTO.NotiType.POST && enc != null) return "/post/" + enc;
        if (type == NotificationsDTO.NotiType.CHAT && enc != null) return "/chat/" + enc;
        if (actor != null && !actor.isBlank() && !"System".equals(actor)) {
            return "/profile/" + java.net.URLEncoder.encode(actor, java.nio.charset.StandardCharsets.UTF_8);
        }
        return "/activity";
    }

    /**
     * The next notifications older than {@code before}. Paging by time rather
     * than page number means deleting one doesn't shift later pages and skip
     * a notification.
     */
    public Page<NotificationsDTO> olderThan(String recipient, Instant before, int size) {
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        return repository.findByRecipientAndTimeBeforeOrderByTimeDesc(recipient, before, PageRequest.of(0, safeSize))
            .map(Notification::toDTO);
    }

    public Page<NotificationsDTO> page(String recipient, int page, int size) {
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        return repository.findByRecipientOrderByTimeDesc(recipient, PageRequest.of(Math.max(0, page), safeSize))
            .map(Notification::toDTO);
    }

    /** Newest first, for /user/me and the old notifications endpoint */
    public List<NotificationsDTO> recent(String recipient) {
        return repository.findTop30ByRecipientOrderByTimeDesc(recipient).stream().map(Notification::toDTO).toList();
    }

    public long count(String recipient) {
        return repository.countByRecipient(recipient);
    }

    /** Deletes one of the recipient's notifications; false if it isn't theirs or doesn't exist */
    public boolean delete(String recipient, String notificationId) {
        boolean deleted = repository.deleteByIdAndRecipient(notificationId, recipient) > 0;
        if (deleted) changed(recipient); // their other tabs
        return deleted;
    }

    public void clear(String recipient) {
        repository.deleteByRecipient(recipient);
        changed(recipient);
    }

    /** Undoing an action (unlike, deleted comment) removes the notification it created */
    public void removeMatching(String recipient, String refId, String actor, String text) {
        repository.deleteByRecipientAndRefIdAndActorAndText(recipient, refId, actor, text);
        changed(recipient);
    }

    public void removeComment(String recipient, String postId, String commenter) {
        removeMatching(recipient, postId, commenter, "Commented on Your Post!");
    }

    /** Removes everything a user was notified about one post or chat */
    public void removeAbout(String recipient, String refId) {
        repository.deleteByRecipientAndRefId(recipient, refId);
        changed(recipient);
    }

    /** Removes everyone's notifications about one post (it was deleted) */
    public void removeAllAbout(String refId) {
        if (refId == null) return;
        List<String> recipients = live == null ? List.of() : mongoTemplate.findDistinct(
            new org.springframework.data.mongodb.core.query.Query(
                org.springframework.data.mongodb.core.query.Criteria.where("refId").is(refId)),
            "recipient", Notification.class, String.class);
        repository.deleteByRefId(refId);
        recipients.forEach(this::changed);
    }

    /** Unfollowing removes the "Started following you" notification */
    public void removeFollow(String recipient, String follower) {
        repository.deleteByRecipientAndActorAndType(recipient, follower, NotificationsDTO.NotiType.PROFILE);
        changed(recipient);
    }

    /**
     * One-time move of notifications still stored inside user documents into
     * the collection. Runs at startup; users without embedded ones are skipped.
     */
    @Override
    public void run(ApplicationArguments args) {
        try {
            Query withEmbedded = new Query(Criteria.where("notifications.0").exists(true));
            List<User> users = mongoTemplate.find(withEmbedded, User.class);
            int moved = 0;
            for (User user : users) {
                moved += migrate(user);
            }
            if (moved > 0) {
                System.out.println("Moved " + moved + " notifications from " + users.size() + " users into the notifications collection");
            }
        } catch (Exception e) {
            System.err.println("Notification migration failed (will retry next start): " + e.getMessage());
        }
    }

    int migrate(User user) {
        List<NotificationsDTO> embedded = user.getNotifications();
        if (embedded == null || embedded.isEmpty()) return 0;
        List<Notification> docs = new ArrayList<>();
        for (NotificationsDTO n : embedded) {
            docs.add(new Notification(user.getUserName(), n.id(), n.userName(), n.noti(),
                n.time() != null ? n.time() : Instant.now(), n.notiType()));
        }
        repository.saveAll(docs);
        // Clear only this field, so nothing else on the user is overwritten
        mongoTemplate.updateFirst(
            new Query(Criteria.where("_id").is(user.getId())),
            new org.springframework.data.mongodb.core.query.Update().set("notifications", new ArrayList<>()),
            User.class);
        user.setNotifications(new ArrayList<>());
        return docs.size();
    }
}
