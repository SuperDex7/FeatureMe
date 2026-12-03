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

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.AdminAccess;
import Feat.FeatureMe.Service.AdminService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/** The admin page: only for ADMIN_USER_IDS; everyone else gets "not found" */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminAccess access;
    private final AdminService admin;
    private final UserService userService;

    public AdminController(AdminAccess access, AdminService admin, UserService userService) {
        this.access = access;
        this.admin = admin;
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
}
