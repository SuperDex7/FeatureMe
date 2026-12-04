package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.AdminAccess;
import Feat.FeatureMe.Service.LaunchEmailService;
import Feat.FeatureMe.Service.LaunchGate;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/** Public: whether FeatureMe is open yet, and when it opens (the countdown on the website and app) */
@RestController
@RequestMapping("/api/launch")
public class LaunchController {

    private final LaunchGate gate;
    private final LaunchEmailService emails;
    private final AdminAccess access;
    private final UserService users;

    public LaunchController(LaunchGate gate, LaunchEmailService emails, AdminAccess access, UserService users) {
        this.gate = gate;
        this.emails = emails;
        this.access = access;
        this.users = users;
    }

    private void requireAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        User user = AuthUtils.isLoggedIn(auth) ? users.findByUsernameOrEmail(auth.getName()).orElse(null) : null;
        access.require(user);
    }

    /** Admin: how many reserved a name before launch, and how many haven't had the "We're live" email */
    @GetMapping("/emails")
    public LaunchEmailService.Status emailStatus() {
        requireAdmin();
        return emails.status(Instant.now());
    }

    /** Admin: email everyone who reserved a name that FeatureMe is open (only once it is) */
    @PostMapping("/emails")
    public Map<String, Object> sendEmails() {
        requireAdmin();
        return Map.of("sending", emails.sendAll(Instant.now()));
    }

    @GetMapping
    public Map<String, Object> status() {
        Instant now = Instant.now();
        Map<String, Object> result = new HashMap<>();
        result.put("open", gate.isOpen(now));
        result.put("launchAt", gate.launchAt() == null ? null : gate.launchAt().toString());
        result.put("now", now.toString()); // so the countdown doesn't depend on the device's clock
        result.put("message", gate.message());
        return result;
    }
}
