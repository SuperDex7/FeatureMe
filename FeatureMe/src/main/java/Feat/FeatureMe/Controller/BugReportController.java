package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.BugReportService;
import Feat.FeatureMe.Service.SaleException;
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
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Boolean> submit(@RequestBody Map<String, String> body, HttpServletRequest request) {
        if (body != null && body.get("website") != null && !body.get("website").isBlank()) {
            return Map.of("sent", true);
        }
        Map<String, String> b = body == null ? Map.of() : body;
        bugs.submit(submission(b), null, currentUser(), clientIp(request), Instant.now());
        return Map.of("sent", true);
    }

    /** The same, as a form with an optional "screenshot" picture (logged in only) */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Boolean> submitWithScreenshot(@RequestParam Map<String, String> fields,
            @RequestParam(value = "screenshot", required = false) MultipartFile screenshot,
            HttpServletRequest request) {
        if (fields.get("website") != null && !fields.get("website").isBlank()) {
            return Map.of("sent", true);
        }
        byte[] picture = null;
        if (screenshot != null && !screenshot.isEmpty()) {
            try {
                picture = screenshot.getBytes();
            } catch (java.io.IOException e) {
                throw new SaleException(HttpStatus.BAD_REQUEST, "Couldn't read the screenshot. Try again.");
            }
        }
        bugs.submit(submission(fields), picture, currentUser(), clientIp(request), Instant.now());
        return Map.of("sent", true);
    }

    private static BugReportService.Submission submission(Map<String, String> b) {
        return new BugReportService.Submission(b.get("description"), b.get("page"), b.get("platform"),
            b.get("device"), b.get("appVersion"), b.get("contactEmail"));
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return AuthUtils.isLoggedIn(authentication)
            ? userService.findByUsernameOrEmail(authentication.getName()).orElse(null) : null;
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
