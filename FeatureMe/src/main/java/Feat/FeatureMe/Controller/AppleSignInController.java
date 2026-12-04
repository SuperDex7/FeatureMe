package Feat.FeatureMe.Controller;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Service.AppleSignInService;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sign in with Apple, for the app and the website.
 *
 * POST /api/user/auth/apple with Apple's identity token:
 *  - an account already linked to that Apple ID: logged in, same as /auth/login
 *  - an account with the same (Apple-verified) email: linked, then logged in
 *  - otherwise: { status: "choose-username", ticket } and the app asks for a
 *    username, then POST /auth/apple/create { ticket, userName } makes the
 *    account and logs in. The ticket lasts 30 minutes.
 *
 * Logged in (outside /auth/, which the login filter skips): /api/user/apple/link
 * links Apple to your account (people who signed up with email, or used
 * "Hide My Email"), and /api/user/sign-in-methods says which ways you can sign in.
 */
@RestController
@RequestMapping("/api/user")
public class AppleSignInController {

    static final String SIGNUPS = "apple_signups";
    private static final Duration SIGNUP_TIME = Duration.ofMinutes(30);
    // Same rule as the sign-up screens: spaces and slashes would break profile links
    private static final Pattern USERNAME = Pattern.compile("^[^\\s/\\\\?#]{3,30}$");
    private static final String DEFAULT_PROFILE_PIC_URL = "https://featuremellc.s3.us-east-2.amazonaws.com/defaults/dpp.jpg";
    private static final String DEFAULT_BANNER_URL = "https://featuremellc.s3.us-east-2.amazonaws.com/defaults/pb.jpg";

    private final AppleSignInService apple;
    private final UserService userService;
    private final JwtService jwtService;
    private final MongoTemplate mongo;

    public AppleSignInController(AppleSignInService apple, UserService userService, JwtService jwtService, MongoTemplate mongo) {
        this.apple = apple;
        this.userService = userService;
        this.jwtService = jwtService;
        this.mongo = mongo;
    }

    /** What the website needs to show Sign in with Apple: its Services ID, or "" (button hidden) */
    @GetMapping("/auth/apple/config")
    public Map<String, String> config() {
        return Map.of("webClientId", apple.webClientId());
    }

    /** { identityToken, authorizationCode?, firstName?, lastName? } (Apple only sends the name the first time) */
    @PostMapping("/auth/apple")
    public ResponseEntity<?> signIn(@RequestBody Map<String, String> body, HttpServletResponse response) {
        AppleSignInService.Identity who = apple.verify(get(body, "identityToken"));

        User user = userService.findByAppleId(who.appleId()).orElse(null);
        if (user == null && who.email() != null && who.emailVerified()) {
            // They already have an account with this email: Apple has confirmed it's theirs
            user = userService.findByUsernameOrEmail(who.email())
                .filter(u -> who.email().equalsIgnoreCase(u.getEmail()))
                .orElse(null);
            if (user != null) {
                if (user.getAppleId() != null) {
                    throw new SaleException(HttpStatus.CONFLICT,
                        "That email's FeatureMe account is linked to a different Apple ID. Log in with your password.");
                }
                userService.linkApple(user.getId(), who.appleId(),
                    apple.refreshToken(get(body, "authorizationCode"), who.clientId()), who.clientId());
            }
        }
        if (user != null) return logIn(user, response);

        // New here: keep what Apple told us while they pick a username
        if (who.email() == null) {
            throw new SaleException(HttpStatus.BAD_REQUEST,
                "Apple didn't share an email. In iPhone Settings > Apple Account > Sign in with Apple, stop using it for FeatureMe, then try again.");
        }
        String ticket = UUID.randomUUID().toString();
        Document pending = new Document("_id", ticket)
            .append("appleId", who.appleId())
            .append("email", who.email())
            .append("clientId", who.clientId())
            .append("refreshToken", apple.refreshToken(get(body, "authorizationCode"), who.clientId()))
            .append("expireAt", Date.from(Instant.now().plus(SIGNUP_TIME)));
        mongo.insert(pending, SIGNUPS);

        Map<String, Object> result = new HashMap<>();
        result.put("status", "choose-username");
        result.put("ticket", ticket);
        result.put("suggestedUserName", suggestUserName(get(body, "firstName"), get(body, "lastName"), who.email()));
        return ResponseEntity.ok(result);
    }

    /** { ticket, userName } — finishes a new account and logs in */
    @PostMapping("/auth/apple/create")
    public ResponseEntity<?> create(@RequestBody Map<String, String> body, HttpServletResponse response) {
        String ticket = get(body, "ticket");
        Document pending = ticket == null ? null : mongo.findById(ticket, Document.class, SIGNUPS);
        if (pending == null || !(pending.get("expireAt") instanceof Date until) || until.before(new Date())) {
            throw new SaleException(HttpStatus.GONE, "That took too long. Sign in with Apple again.");
        }
        String userName = get(body, "userName");
        if (userName == null || !USERNAME.matcher(userName).matches()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Pick a username of 3 to 30 characters, with no spaces or slashes.");
        }
        String appleId = pending.getString("appleId");
        if (userService.findByAppleId(appleId).isPresent()) {
            throw new SaleException(HttpStatus.CONFLICT, "This Apple ID already has a FeatureMe account. Sign in with Apple again.");
        }
        if (userService.existsByUserName(userName)) {
            throw new SaleException(HttpStatus.CONFLICT, "That username is taken.");
        }
        String email = pending.getString("email");
        if (userService.existsByEmail(email)) {
            throw new SaleException(HttpStatus.CONFLICT, "There's already an account with that email. Log in with your password.");
        }

        User user = new User();
        user.setUserName(userName);
        user.setEmail(email);
        user.setPassword(userService.unusablePassword());
        user.setNoPassword(true);
        user.setAppleId(appleId);
        user.setAppleClientId(pending.getString("clientId"));
        user.setAppleRefreshToken(pending.getString("refreshToken"));
        user.setRole("USER");
        user.setBio("");
        user.setAbout("");
        user.setLocation("");
        user.setProfilePic(DEFAULT_PROFILE_PIC_URL);
        user.setBanner(DEFAULT_BANNER_URL);
        user.setSocialMedia(new ArrayList<>());
        user.setBadges(new ArrayList<>());
        user.setDemo(new ArrayList<>());
        user.setFeaturedOn(new ArrayList<>());
        user.setPosts(new ArrayList<>());
        User created;
        try {
            created = userService.createUserWithEncodedPassword(user);
        } catch (IllegalArgumentException | org.springframework.dao.DuplicateKeyException e) {
            throw new SaleException(HttpStatus.CONFLICT, "That username was just taken. Pick another.");
        }
        mongo.remove(new Query(Criteria.where("_id").is(ticket)), SIGNUPS);
        return logIn(created, response);
    }

    /** Which ways the logged-in account can sign in: { apple, password } */
    @GetMapping("/sign-in-methods")
    public Map<String, Object> methods() {
        User me = me();
        Map<String, Object> result = new HashMap<>();
        result.put("apple", me.getAppleId() != null);
        result.put("password", !me.isNoPassword());
        result.put("email", me.getEmail());
        return result;
    }

    /** { identityToken, authorizationCode? } — adds Sign in with Apple to the logged-in account */
    @PostMapping("/apple/link")
    public Map<String, Object> link(@RequestBody Map<String, String> body) {
        User me = me();
        AppleSignInService.Identity who = apple.verify(get(body, "identityToken"));
        User other = userService.findByAppleId(who.appleId()).orElse(null);
        if (other != null && !other.getId().equals(me.getId())) {
            throw new SaleException(HttpStatus.CONFLICT, "That Apple ID is already used by another FeatureMe account.");
        }
        userService.linkApple(me.getId(), who.appleId(),
            apple.refreshToken(get(body, "authorizationCode"), who.clientId()), who.clientId());
        return Map.of("apple", true, "password", !me.isNoPassword());
    }

    /** Stops signing in with Apple (only once they have a password, so they aren't locked out) */
    @DeleteMapping("/apple/link")
    public Map<String, Object> unlink() {
        User me = me();
        if (me.isNoPassword()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Set a password first, so you can still log in.");
        }
        if (me.getAppleId() != null) {
            apple.revoke(me.getAppleRefreshToken(), me.getAppleClientId());
            userService.unlinkApple(me.getId());
        }
        return Map.of("apple", false, "password", true);
    }

    // ------------------------------------------------------------------

    private User me() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        User user = AuthUtils.isLoggedIn(authentication)
            ? userService.findByUsernameOrEmail(authentication.getName()).orElse(null) : null;
        if (user == null) throw new SaleException(HttpStatus.UNAUTHORIZED, "Log in first.");
        return user;
    }

    /** The same login as /auth/login: cookie for the website, token for the app */
    private ResponseEntity<?> logIn(User user, HttpServletResponse response) {
        if ("BANNED".equals(user.getRole())) {
            throw new SaleException(HttpStatus.FORBIDDEN, "This account has been banned.");
        }
        String token = jwtService.generateToken(user.getEmail(), user.getRole(), user.getEmail());
        response.addHeader(HttpHeaders.SET_COOKIE, UserController.sessionCookie(token, Duration.ofHours(24)).toString());
        Map<String, Object> result = new HashMap<>();
        result.put("status", "logged-in");
        result.put("message", "Login successful");
        result.put("username", user.getUserName());
        result.put("email", user.getEmail());
        result.put("token", token);
        return ResponseEntity.ok(result);
    }

    private static String get(Map<String, String> body, String key) {
        if (body == null) return null;
        String value = body.get(key);
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** A starting suggestion from their name or email, e.g. "janedoe"; they can change it */
    static String suggestUserName(String firstName, String lastName, String email) {
        String base = ((firstName == null ? "" : firstName) + (lastName == null ? "" : lastName));
        if (base.isBlank() && email != null && !email.endsWith("@privaterelay.appleid.com")) {
            base = email.substring(0, Math.max(0, email.indexOf('@')));
        }
        String clean = base.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._]", "");
        if (clean.length() > 30) clean = clean.substring(0, 30);
        return clean.length() >= 3 ? clean : "";
    }
}
