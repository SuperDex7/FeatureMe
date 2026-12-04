package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.BugReportService;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;
import jakarta.servlet.http.HttpServletRequest;

/** "Report a bug" (website footer, app Settings). Open to everyone; the admin page lists them. */
@RestController
@RequestMapping("/api/bug-reports")
public class BugReportController {

    private final BugReportService bugs;
    private final UserService userService;

    public BugReportController(BugReportService bugs, UserService userService) {
        this.bugs = bugs;
        this.userService = userService;
    }

    /**
     * { description, page?, platform?, device?, appVersion?, contactEmail?, website? }
     * "website" is a field people never see: bots fill it in, and their report is quietly dropped.
     */
    @PostMapping
    public Map<String, Boolean> submit(@RequestBody Map<String, String> body, HttpServletRequest request) {
        if (body != null && body.get("website") != null && !body.get("website").isBlank()) {
            return Map.of("sent", true);
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = AuthUtils.isLoggedIn(authentication)
            ? userService.findByUsernameOrEmail(authentication.getName()).orElse(null) : null;
        Map<String, String> b = body == null ? Map.of() : body;
        bugs.submit(new BugReportService.Submission(b.get("description"), b.get("page"), b.get("platform"),
            b.get("device"), b.get("appVersion"), b.get("contactEmail")), user, clientIp(request), Instant.now());
        return Map.of("sent", true);
    }

    /** Same as the rate limiter: nginx sets X-Real-IP, and the last X-Forwarded-For hop is ours */
    static String clientIp(HttpServletRequest request) {
        String real = request.getHeader("X-Real-IP");
        if (real != null && !real.isBlank()) return real.trim();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] hops = forwarded.split(",");
            return hops[hops.length - 1].trim();
        }
        return request.getRemoteAddr();
    }
}
