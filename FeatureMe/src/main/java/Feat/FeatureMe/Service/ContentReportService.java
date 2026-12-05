package Feat.FeatureMe.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import Feat.FeatureMe.Entity.ChatMessage;
import Feat.FeatureMe.Entity.ContentReport;
import Feat.FeatureMe.Entity.PostComment;
import Feat.FeatureMe.Entity.Posts;
import Feat.FeatureMe.Entity.PurchaseReport;
import Feat.FeatureMe.Entity.User;

/** Reports of posts, comments, profiles and messages, for the admin page */
@Service
public class ContentReportService {

    /** What each kind of thing can be reported for (the web app shows these in words) */
    public static final Map<String, Set<String>> REASONS = Map.of(
        ContentReport.POST, Set.of("SPAM", "STOLEN_MUSIC", "SEXUAL", "HATE", "VIOLENCE", "OTHER"),
        ContentReport.COMMENT, Set.of("SPAM", "HARASSMENT", "HATE", "SEXUAL", "OTHER"),
        ContentReport.PROFILE, Set.of("IMPERSONATION", "INAPPROPRIATE_IMAGE", "SPAM", "HATE", "OTHER"),
        ContentReport.MESSAGE, Set.of("SPAM", "HARASSMENT", "SEXUAL", "THREATS", "OTHER"));

    /** Enough for anyone honest; stops one account flooding the queue */
    static final int DAILY_LIMIT = 20;
    private static final int CONTEXT_BEFORE = 5;

    private final MongoTemplate mongoTemplate;
    private final ChatService chatService;

    public ContentReportService(MongoTemplate mongoTemplate, ChatService chatService) {
        this.mongoTemplate = mongoTemplate;
        this.chatService = chatService;
    }

    public void report(String type, String targetId, String reason, String details, User reporter, Instant now) {
        Set<String> reasons = type == null ? null : REASONS.get(type);
        if (reasons == null) throw new SaleException(HttpStatus.BAD_REQUEST, "You can't report that.");
        if (reason == null || !reasons.contains(reason)) throw new SaleException(HttpStatus.BAD_REQUEST, "Pick what's wrong.");
        if (targetId == null || targetId.isBlank()) throw new SaleException(HttpStatus.BAD_REQUEST, "You can't report that.");
        long today = mongoTemplate.count(new Query(Criteria.where("reporterId").is(reporter.getId())
            .and("createdAt").gte(now.minus(Duration.ofDays(1)))), ContentReport.class);
        if (today >= DAILY_LIMIT) {
            throw new SaleException(HttpStatus.TOO_MANY_REQUESTS, "You've sent a lot of reports today. Try again tomorrow.");
        }

        ContentReport r = new ContentReport();
        r.setType(type);
        r.setReason(reason);
        String text = details == null ? "" : details.strip();
        r.setDetails(text.length() > 1000 ? text.substring(0, 1000) : text);
        r.setReporterId(reporter.getId());
        r.setReporterUserName(reporter.getUserName());
        r.setStatus(PurchaseReport.OPEN);
        r.setCreatedAt(now);
        switch (type) {
            case ContentReport.POST -> post(r, targetId);
            case ContentReport.COMMENT -> comment(r, targetId);
            case ContentReport.PROFILE -> profile(r, targetId);
            default -> message(r, targetId, reporter);
        }
        if (reporter.getUserName().equals(r.getOwnerUserName())) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "That's yours.");
        }
        try {
            mongoTemplate.insert(r);
        } catch (DuplicateKeyException e) {
            throw new SaleException(HttpStatus.CONFLICT, "You've already reported this. We'll take a look.");
        }
        System.out.println("Report: @" + reporter.getUserName() + " reported " + type + " " + r.getTargetId() + " (" + reason + ")");
    }

    private static SaleException notFound() {
        return new SaleException(HttpStatus.NOT_FOUND, "It may have been deleted already.");
    }

    private void post(ContentReport r, String postId) {
        Posts p = mongoTemplate.findById(postId, Posts.class);
        if (p == null) throw notFound();
        r.setTargetId(p.getId());
        r.setPostId(p.getId());
        User author = p.getAuthor();
        if (author != null) {
            r.setOwnerId(author.getId());
            r.setOwnerUserName(author.getUserName());
        }
        String description = p.getDescription() == null ? "" : p.getDescription();
        r.setText(p.getTitle() + (description.isBlank() ? "" : "\n\n" + description));
    }

    private void comment(ContentReport r, String commentId) {
        PostComment c = mongoTemplate.findById(commentId, PostComment.class);
        if (c == null) throw notFound();
        r.setTargetId(c.getId());
        r.setPostId(c.getPostId());
        r.setOwnerUserName(c.getUserName());
        User owner = byUserName(c.getUserName());
        if (owner != null) r.setOwnerId(owner.getId());
        r.setText(c.getComment());
    }

    /** By user name (what the profile page has) */
    private void profile(ContentReport r, String userName) {
        User u = byUserName(userName);
        if (u == null) throw notFound();
        r.setTargetId(u.getId());
        r.setOwnerId(u.getId());
        r.setOwnerUserName(u.getUserName());
        List<String> parts = new ArrayList<>();
        if (u.getBio() != null && !u.getBio().isBlank()) parts.add(u.getBio());
        if (u.getAbout() != null && !u.getAbout().isBlank()) parts.add(u.getAbout());
        if (u.getLocation() != null && !u.getLocation().isBlank()) parts.add("Location: " + u.getLocation());
        r.setText(String.join("\n\n", parts));
        r.setImageUrl(u.getProfilePic());
        r.setBannerUrl(u.getBanner());
    }

    /** Only people in the conversation can report a message in it */
    private void message(ContentReport r, String messageId, User reporter) {
        ChatMessage m = mongoTemplate.findById(messageId, ChatMessage.class);
        if (m == null || !chatService.isUserInChat(m.getChatRoomId(), reporter.getUserName())) throw notFound();
        if (m.getType() != ChatMessage.MessageType.CHAT && m.getType() != ChatMessage.MessageType.FILE
                && m.getType() != ChatMessage.MessageType.PRIVATE_MESSAGE) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "You can't report that.");
        }
        r.setTargetId(m.getId());
        r.setOwnerUserName(m.getSender());
        User owner = byUserName(m.getSender());
        if (owner != null) r.setOwnerId(owner.getId());
        r.setText(m.getMessage());
        List<ChatMessage> before = mongoTemplate.find(new Query(Criteria.where("chatRoomId").is(m.getChatRoomId())
            .and("time").lt(m.getTime()).and("type").in("CHAT", "FILE", "PRIVATE_MESSAGE"))
            .with(Sort.by(Sort.Direction.DESC, "time")).limit(CONTEXT_BEFORE), ChatMessage.class);
        List<ContentReport.ContextMessage> context = new ArrayList<>();
        for (ChatMessage c : before) context.add(new ContentReport.ContextMessage(c.getId(), c.getSender(), c.getMessage(), c.getTime()));
        Collections.reverse(context);
        context.add(new ContentReport.ContextMessage(m.getId(), m.getSender(), m.getMessage(), m.getTime()));
        r.setContext(context);
    }

    private User byUserName(String userName) {
        return userName == null ? null : mongoTemplate.findOne(new Query(Criteria.where("userName").is(userName)), User.class);
    }

    // ---- Admin -----------------------------------------------------------------

    public List<ContentReport> list(boolean open, int page, int size) {
        Criteria which = open ? Criteria.where("status").is(PurchaseReport.OPEN)
            : Criteria.where("status").ne(PurchaseReport.OPEN);
        return mongoTemplate.find(new Query(which).with(Sort.by(open ? Sort.Direction.ASC : Sort.Direction.DESC,
            open ? "createdAt" : "closedAt")).skip((long) page * size).limit(size), ContentReport.class);
    }

    public long openCount() {
        return mongoTemplate.count(new Query(Criteria.where("status").is(PurchaseReport.OPEN)), ContentReport.class);
    }

    public void close(String reportId, String outcome, String note, User admin, Instant now) {
        if (!PurchaseReport.RESOLVED.equals(outcome) && !PurchaseReport.DISMISSED.equals(outcome)) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Choose resolved or dismissed.");
        }
        String text = note == null ? "" : note.strip();
        long changed = mongoTemplate.updateFirst(
            new Query(Criteria.where("_id").is(reportId).and("status").is(PurchaseReport.OPEN)),
            new Update().set("status", outcome).set("note", text.length() > 1000 ? text.substring(0, 1000) : text)
                .set("closedBy", admin.getUserName()).set("closedAt", now),
            ContentReport.class).getModifiedCount();
        if (changed == 0) {
            boolean exists = mongoTemplate.exists(new Query(Criteria.where("_id").is(reportId)), ContentReport.class);
            throw exists ? new SaleException(HttpStatus.CONFLICT, "This report was already closed.")
                : new SaleException(HttpStatus.NOT_FOUND, "Report not found.");
        }
    }

    /** What the admin page can record as done on a report */
    static final Set<String> ACTION_KEYS = Set.of("post", "comment", "pic", "banner", "timeout");

    /**
     * Notes that something was done about an open report (e.g. "Deleted the comment"),
     * so it shows there until the report is closed, even after a reload.
     */
    public ContentReport.TakenAction recordAction(String reportId, String key, String did, User admin, Instant now) {
        if (key == null || !ACTION_KEYS.contains(key)) throw new SaleException(HttpStatus.BAD_REQUEST, "Unknown action.");
        String text = did == null ? "" : did.strip();
        if (text.isEmpty()) throw new SaleException(HttpStatus.BAD_REQUEST, "Say what was done.");
        ContentReport.TakenAction action = new ContentReport.TakenAction(key, text.length() > 200 ? text.substring(0, 200) : text,
            admin.getUserName(), now);
        long changed = mongoTemplate.updateFirst(
            new Query(Criteria.where("_id").is(reportId).and("status").is(PurchaseReport.OPEN)),
            new Update().push("actions", action), ContentReport.class).getModifiedCount();
        if (changed == 0) {
            boolean exists = mongoTemplate.exists(new Query(Criteria.where("_id").is(reportId)), ContentReport.class);
            throw exists ? new SaleException(HttpStatus.CONFLICT, "This report was already closed.")
                : new SaleException(HttpStatus.NOT_FOUND, "Report not found.");
        }
        return action;
    }
}
