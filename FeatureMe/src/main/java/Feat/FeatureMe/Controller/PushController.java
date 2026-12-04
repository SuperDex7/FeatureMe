package Feat.FeatureMe.Controller;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.PushService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;

/** Phone push notifications: this device's token, and which kinds you get (see PushService) */
@RestController
@RequestMapping("/api/push")
public class PushController {

    private final PushService push;
    private final UserService userService;

    public PushController(PushService push, UserService userService) {
        this.push = push;
        this.userService = userService;
    }

    private String me() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = AuthUtils.isLoggedIn(authentication)
            ? userService.findByUsernameOrEmail(authentication.getName()).orElse(null) : null;
        if (user == null) throw new SaleException(HttpStatus.UNAUTHORIZED, "Log in first.");
        return user.getUserName();
    }

    /** { token: "ExponentPushToken[...]", platform: "ios" } */
    @PostMapping("/token")
    public Map<String, Boolean> register(@RequestBody Map<String, String> body) {
        push.register(me(), body == null ? null : body.get("token"), body == null ? null : body.get("platform"), Instant.now());
        return Map.of("registered", true);
    }

    /** { token } — this device stops getting your pushes (logging out) */
    @DeleteMapping("/token")
    public Map<String, Boolean> unregister(@RequestBody(required = false) Map<String, String> body) {
        push.unregister(me(), body == null ? null : body.get("token"));
        return Map.of("registered", false);
    }

    @GetMapping("/settings")
    public Map<String, Boolean> settings() {
        return push.settings(me());
    }

    /** { likes: false, ... } — only the kinds given change */
    @PutMapping("/settings")
    public Map<String, Boolean> update(@RequestBody Map<String, Boolean> changes) {
        return push.updateSettings(me(), changes);
    }
}
