package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.ContentReportService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/** Reporting a post, comment, profile or message (buyer reports are in PurchaseController) */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ContentReportService reports;
    private final UserService userService;

    public ReportController(ContentReportService reports, UserService userService) {
        this.reports = reports;
        this.userService = userService;
    }

    public record ReportRequest(String type, String targetId, String reason, String details) { }

    @PostMapping
    public Map<String, Boolean> report(@RequestBody ReportRequest body) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = AuthUtils.isLoggedIn(authentication)
            ? userService.findByUsernameOrEmail(authentication.getName()).orElse(null) : null;
        if (user == null) throw new SaleException(HttpStatus.UNAUTHORIZED, "Log in first.");
        if (body == null) throw new SaleException(HttpStatus.BAD_REQUEST, "Pick what's wrong.");
        reports.report(body.type(), body.targetId(), body.reason(), body.details(), user, Instant.now());
        return Map.of("reported", true);
    }
}
