package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.AdminAction;
import Feat.FeatureMe.Entity.BugReport;
import Feat.FeatureMe.Entity.ContentReport;
import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.AdminAccess;
import Feat.FeatureMe.Service.AdminService;
import Feat.FeatureMe.Service.BugReportService;
import Feat.FeatureMe.Service.ContentReportService;
import Feat.FeatureMe.Service.ModerationService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/** The admin page: only for ADMIN_USER_IDS; everyone else gets "not found" */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminAccess access;
    private final AdminService admin;
    private final ModerationService moderation;
    private final ContentReportService contentReports;
    private final UserService userService;
    private final BugReportService bugReports;

    public AdminController(AdminAccess access, AdminService admin, ModerationService moderation,
            ContentReportService contentReports, UserService userService, BugReportService bugReports) {
        this.bugReports = bugReports;
        this.contentReports = contentReports;
        this.access = access;
        this.admin = admin;
        this.moderation = moderation;
        this.userService = userService;
    }

    private User requireAdmin() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = AuthUtils.isLoggedIn(authentication)
            ? userService.findByUsernameOrEmail(authentication.getName()).orElse(null) : null;
        access.require(user);
        return user;
    }

    /** Buyer reports: open ones oldest first, closed ones newest first */
    @GetMapping("/reports")
    public Map<String, Object> reports(@RequestParam(defaultValue = "open") String status,
            @RequestParam(defaultValue = "0") int page) {
        requireAdmin();
        boolean open = !"closed".equals(status);
        List<AdminService.AdminReport> items = admin.reports(open, Math.max(0, page), 20);
        return Map.of("items", items, "openCount", admin.openReportCount(), "hasMore", items.size() == 20);
    }

    public record CloseRequest(String outcome, String note) { }

    @PostMapping("/reports/{id}/close")
    public Map<String, Boolean> close(@PathVariable String id, @RequestBody CloseRequest body) {
        User user = requireAdmin();
        if (body == null) throw new SaleException(HttpStatus.BAD_REQUEST, "Choose resolved or dismissed.");
        admin.closeReport(id, body.outcome(), body.note(), user);
        return Map.of("closed", true);
    }

    /** Payments to creators that are stuck, open disputes, and the last 30 days */
    @GetMapping("/money")
    public AdminService.Money money() {
        requireAdmin();
        return admin.money(Instant.now());
    }

    // ---- Moderation ------------------------------------------------------------

    public record ReasonRequest(String reason) { }

    public record TimeoutRequest(String length, String reason) { }

    /** By email, or user names starting with q */
    @GetMapping("/users")
    public List<ModerationService.UserSummary> searchUsers(@RequestParam(defaultValue = "") String q) {
        requireAdmin();
        return moderation.searchUsers(q, Instant.now());
    }

    @GetMapping("/users/{id}")
    public ModerationService.UserView user(@PathVariable String id) {
        requireAdmin();
        return moderation.user(id, Instant.now());
    }

    @PostMapping("/users/{id}/timeout")
    public ModerationService.UserView timeOut(@PathVariable String id, @RequestBody TimeoutRequest body) {
        User user = requireAdmin();
        moderation.timeOut(id, body == null ? null : body.length(), body == null ? null : body.reason(), user, Instant.now());
        return moderation.user(id, Instant.now());
    }

    @PostMapping("/users/{id}/timeout/end")
    public ModerationService.UserView endTimeout(@PathVariable String id) {
        User user = requireAdmin();
        moderation.endTimeout(id, user, Instant.now());
        return moderation.user(id, Instant.now());
    }

    @PostMapping("/users/{id}/ban")
    public ModerationService.UserView ban(@PathVariable String id, @RequestBody(required = false) ReasonRequest body) {
        User user = requireAdmin();
        moderation.ban(id, body == null ? null : body.reason(), user, Instant.now());
        return moderation.user(id, Instant.now());
    }

    @PostMapping("/users/{id}/unban")
    public ModerationService.UserView unban(@PathVariable String id) {
        User user = requireAdmin();
        moderation.unban(id, user, Instant.now());
        return moderation.user(id, Instant.now());
    }

    /** ref: a post link or id */
    @GetMapping("/post")
    public ModerationService.PostView post(@RequestParam String ref) {
        requireAdmin();
        return moderation.post(ref);
    }

    @PostMapping("/posts/{id}/hold")
    public ModerationService.PostView holdPost(@PathVariable String id, @RequestBody(required = false) ReasonRequest body) {
        User user = requireAdmin();
        moderation.holdPost(id, body == null ? null : body.reason(), user, Instant.now());
        return moderation.post(id);
    }

    @PostMapping("/posts/{id}/release")
    public ModerationService.PostView releasePost(@PathVariable String id) {
        User user = requireAdmin();
        moderation.releasePost(id, user, Instant.now());
        return moderation.post(id);
    }

    @PostMapping("/posts/{id}/delete")
    public Map<String, Boolean> deletePost(@PathVariable String id, @RequestBody(required = false) ReasonRequest body) {
        User user = requireAdmin();
        moderation.deletePost(id, body == null ? null : body.reason(), user, Instant.now());
        return Map.of("deleted", true);
    }

    @GetMapping("/actions")
    public List<AdminAction> actions() {
        requireAdmin();
        return moderation.recentActions(20);
    }

    /** This week against last week */
    @GetMapping("/numbers")
    public ModerationService.Numbers numbers() {
        requireAdmin();
        return moderation.numbers(Instant.now());
    }

    // ---- Content: comments, pictures, reports ------------------------------------

    @PostMapping("/comments/{id}/delete")
    public Map<String, Boolean> deleteComment(@PathVariable String id, @RequestBody(required = false) ReasonRequest body) {
        User user = requireAdmin();
        moderation.deleteComment(id, body == null ? null : body.reason(), user, Instant.now());
        return Map.of("deleted", true);
    }

    public record ImageRequest(String which, String reason) { }

    /** which: profilePic or banner */
    @PostMapping("/users/{id}/remove-image")
    public Map<String, Boolean> removeImage(@PathVariable String id, @RequestBody ImageRequest body) {
        User user = requireAdmin();
        if (body == null) throw new SaleException(HttpStatus.BAD_REQUEST, "Choose the picture or the banner.");
        moderation.removeImage(id, body.which(), body.reason(), user, Instant.now());
        return Map.of("removed", true);
    }

    /** Reports of posts, comments, profiles and messages */
    @GetMapping("/content-reports")
    public Map<String, Object> contentReports(@RequestParam(defaultValue = "open") String status,
            @RequestParam(defaultValue = "0") int page) {
        requireAdmin();
        List<ContentReport> items = contentReports.list(!"closed".equals(status), Math.max(0, page), 20);
        return Map.of("items", items, "openCount", contentReports.openCount(), "hasMore", items.size() == 20);
    }

    public record ActionRequest(String key, String did) { }

    /** Records something done about an open report; it stays open until closed */
    @PostMapping("/content-reports/{id}/actions")
    public ContentReport.TakenAction contentReportAction(@PathVariable String id, @RequestBody ActionRequest body) {
        User user = requireAdmin();
        if (body == null) throw new SaleException(HttpStatus.BAD_REQUEST, "Unknown action.");
        return contentReports.recordAction(id, body.key(), body.did(), user, Instant.now());
    }

    @PostMapping("/content-reports/{id}/close")
    public Map<String, Boolean> closeContentReport(@PathVariable String id, @RequestBody CloseRequest body) {
        User user = requireAdmin();
        if (body == null) throw new SaleException(HttpStatus.BAD_REQUEST, "Choose resolved or dismissed.");
        contentReports.close(id, body.outcome(), body.note(), user, Instant.now());
        return Map.of("closed", true);
    }

    /** "Report a bug" reports: open ones oldest first, closed ones newest first */
    @GetMapping("/bug-reports")
    public Map<String, Object> bugReports(@RequestParam(defaultValue = "open") String status,
            @RequestParam(defaultValue = "0") int page) {
        requireAdmin();
        List<BugReport> items = bugReports.list(!"closed".equals(status), Math.max(0, page), 20);
        return Map.of("items", items, "openCount", bugReports.openCount(), "hasMore", items.size() == 20);
    }

    /** { outcome: FIXED | DISMISSED, note } */
    @PostMapping("/bug-reports/{id}/close")
    public Map<String, Boolean> closeBugReport(@PathVariable String id, @RequestBody CloseRequest body) {
        User user = requireAdmin();
        if (body == null) throw new SaleException(HttpStatus.BAD_REQUEST, "Choose fixed or dismissed.");
        bugReports.close(id, body.outcome(), body.note(), user, Instant.now());
        return Map.of("closed", true);
    }
}
