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
import Feat.FeatureMe.Service.GoogleSignInService;
import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.SaleException;
import Feat.FeatureMe.Service.UserService;
import Feat.FeatureMe.config.AuthUtils;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sign in with Apple and Sign in with Google, for the app and the website.
 *
 * POST /api/user/auth/apple { identityToken, authorizationCode?, firstName?, lastName? }
 * or POST /api/user/auth/google { idToken }:
 *  - an account already linked to that Apple / Google ID: logged in, same as /auth/login
 *  - an account with the same email (confirmed by Apple / Google): linked, then logged in
 *  - otherwise: { status: "choose-username", ticket, suggestedUserName }; the
 *    app asks for a username, then POST /auth/social/create { ticket, userName }
 *    makes the account and logs in. The ticket lasts 30 minutes.
 *
 * Logged in (outside /auth/, which the login filter skips): /api/user/apple/link
 * and /api/user/google/link add or remove a way to sign in, and
 * /api/user/sign-in-methods says which ways you have. You can't remove your
 * last way in.
 */
@RestController
@RequestMapping("/api/user")
public class SocialSignInController {

    static final String SIGNUPS = "social_signups";
    private static final Duration SIGNUP_TIME = Duration.ofMinutes(30);
    // Same rule as the sign-up screens: spaces and slashes would break profile links
    private static final Pattern USERNAME = Pattern.compile("^[^\\s/\\\\?#]{3,30}$");
    private static final String DEFAULT_PROFILE_PIC_URL = "https://featuremellc.s3.us-east-2.amazonaws.com/defaults/dpp.jpg";
    private static final String DEFAULT_BANNER_URL = "https://featuremellc.s3.us-east-2.amazonaws.com/defaults/pb.jpg";

    enum Provider {
        APPLE("Apple"), GOOGLE("Google");

        final String label;

        Provider(String label) {
            this.label = label;
        }
    }

    /** Who Apple or Google says this is, the same shape for both */
    record Who(Provider provider, String id, String email, boolean emailVerified, String appleClientId) { }

    private final AppleSignInService apple;
    private final GoogleSignInService google;
    private final UserService userService;
    private final JwtService jwtService;
    private final MongoTemplate mongo;

    public SocialSignInController(AppleSignInService apple, GoogleSignInService google, UserService userService,
            JwtService jwtService, MongoTemplate mongo) {
        this.apple = apple;
        this.google = google;
        this.userService = userService;
        this.jwtService = jwtService;
        this.mongo = mongo;
    }

    // Before launch only admins and early-access accounts can log in, and nobody can sign up.
    // Optional, so tests that build this by hand behave as after launch.
    private Feat.FeatureMe.Service.LaunchGate launchGate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setLaunchGate(Feat.FeatureMe.Service.LaunchGate launchGate) {
        this.launchGate = launchGate;
    }

    /** What the app and website need to show the buttons: client IDs, "" where not set up yet */
    @GetMapping("/auth/social/config")
    public Map<String, String> config() {
        return Map.of(
            "appleWebClientId", apple.webClientId(),
            "googleWebClientId", google.webClientId(),
            "googleIosClientId", google.iosClientId());
    }

    @PostMapping("/auth/apple")
    public ResponseEntity<?> apple(@RequestBody Map<String, String> body, HttpServletResponse response) {
        Who who = appleWho(body);
        return signIn(who, get(body, "firstName"), get(body, "lastName"), () -> appleRefreshToken(who, body), response);
    }

    @PostMapping("/auth/google")
    public ResponseEntity<?> google(@RequestBody Map<String, String> body, HttpServletResponse response) {
        GoogleSignInService.Identity g = google.verify(get(body, "idToken"));
        return signIn(new Who(Provider.GOOGLE, g.googleId(), g.email(), g.emailVerified(), null),
            get(body, "firstName"), get(body, "lastName"), () -> null, response);
    }

    private Who appleWho(Map<String, String> body) {
        AppleSignInService.Identity a = apple.verify(get(body, "identityToken"));
        // Only exchanged once we know the code is needed (it can be used once, within 5 minutes)
        return new Who(Provider.APPLE, a.appleId(), a.email(), a.emailVerified(), a.clientId());
    }

    private String appleRefreshToken(Who who, Map<String, String> body) {
        return who.provider() == Provider.APPLE ? apple.refreshToken(get(body, "authorizationCode"), who.appleClientId()) : null;
    }

    /** @param appleRefreshToken exchanges Apple's one-time code, only when the link is being made */
    private ResponseEntity<?> signIn(Who who, String firstName, String lastName,
            java.util.function.Supplier<String> appleRefreshToken, HttpServletResponse response) {
        User user = linkedTo(who);
        if (user == null && who.email() != null && who.emailVerified()) {
            // They already have an account with this email, and Apple / Google has confirmed it's theirs
            user = userService.findByUsernameOrEmail(who.email())
                .filter(u -> who.email().equalsIgnoreCase(u.getEmail()))
                .orElse(null);
            if (user != null && !user.isEmailConfirmed()) {
                // Older account whose email we never confirmed: whoever made it may not own the email,
                // so don't hand it over. They log in with the password (or reset it, which confirms it).
                throw new SaleException(HttpStatus.CONFLICT, "There's already a FeatureMe account with this email. "
                    + "Log in with your password, then turn on " + who.provider().label
                    + " in Edit profile > Account. Forgot it? Use Forgot password.");
            }
            if (user != null) {
                if (providerId(user, who.provider()) != null) {
                    throw new SaleException(HttpStatus.CONFLICT, "That email's FeatureMe account is linked to a different "
                        + who.provider().label + " account. Log in with your password.");
                }
                if (launchGate != null) launchGate.requireCanLogIn(user, Instant.now());
                link(user, who, appleRefreshToken.get());
            }
        }
        if (user != null) return logIn(user, response);

        // New here: keep what they told us while they pick a username
        if (who.email() == null) {
            throw new SaleException(HttpStatus.BAD_REQUEST, who.provider() == Provider.APPLE
                ? "Apple didn't share an email. In iPhone Settings > Apple Account > Sign in with Apple, stop using it for FeatureMe, then try again."
                : "Google didn't share an email. Try again, or sign up with your email.");
        }
        String ticket = UUID.randomUUID().toString();
        mongo.insert(new Document("_id", ticket)
            .append("provider", who.provider().name())
            .append("providerId", who.id())
            .append("email", who.email())
            .append("appleClientId", who.appleClientId())
            .append("appleRefreshToken", appleRefreshToken.get())
            .append("expireAt", Date.from(Instant.now().plus(SIGNUP_TIME))), SIGNUPS);

        Map<String, Object> result = new HashMap<>();
        result.put("status", "choose-username");
        result.put("ticket", ticket);
        result.put("suggestedUserName", suggestUserName(firstName, lastName, who.email()));
        return ResponseEntity.ok(result);
    }

    /** { ticket, userName } — finishes a new account and logs in */
    @PostMapping("/auth/social/create")
    public ResponseEntity<?> create(@RequestBody Map<String, String> body, HttpServletResponse response) {
        String ticket = get(body, "ticket");
        Document pending = ticket == null ? null : mongo.findById(ticket, Document.class, SIGNUPS);
        if (pending == null || !(pending.get("expireAt") instanceof Date until) || until.before(new Date())) {
            throw new SaleException(HttpStatus.GONE, "That took too long. Sign in again.");
        }
        Provider provider = Provider.valueOf(pending.getString("provider"));
        String userName = get(body, "userName");
        if (userName == null || !USERNAME.matcher(userName).matches()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Pick a username of 3 to 30 characters, with no spaces or slashes.");
        }
        String providerId = pending.getString("providerId");
        if ((provider == Provider.APPLE ? userService.findByAppleId(providerId) : userService.findByGoogleId(providerId)).isPresent()) {
            throw new SaleException(HttpStatus.CONFLICT, "This " + provider.label + " account already has a FeatureMe account. Sign in again.");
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
        user.setEmailConfirmed(true); // only signed-up emails Apple / Google confirmed get here
        if (provider == Provider.APPLE) {
            user.setAppleId(providerId);
            user.setAppleClientId(pending.getString("appleClientId"));
            user.setAppleRefreshToken(pending.getString("appleRefreshToken"));
        } else {
            user.setGoogleId(providerId);
        }
        user.setRole("USER");
        boolean reserved = launchGate != null && !launchGate.isOpen(Instant.now());
        if (reserved) user.setReservedAt(Instant.now()); // emailed when FeatureMe opens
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
        if (reserved && launchGate.reservesOnly(created, Instant.now())) {
            // Before launch: the name is theirs, but no login until it opens
            Map<String, Object> result = new HashMap<>();
            result.put("status", "reserved");
            result.put("username", created.getUserName());
            result.put("launchAt", launchGate.launchAt().toString());
            return ResponseEntity.ok(result);
        }
        return logIn(created, response);
    }

    /** Which ways the logged-in account can sign in: { apple, google, password, email } */
    @GetMapping("/sign-in-methods")
    public Map<String, Object> methods() {
        return methodsOf(me());
    }

    /** { identityToken, authorizationCode? } — adds Sign in with Apple to the logged-in account */
    @PostMapping("/apple/link")
    public Map<String, Object> linkApple(@RequestBody Map<String, String> body) {
        User me = me();
        Who who = appleWho(body);
        linkToMe(me, who, appleRefreshToken(who, body));
        me.setAppleId(who.id());
        return methodsOf(me);
    }

    /** { idToken } — adds Sign in with Google to the logged-in account */
    @PostMapping("/google/link")
    public Map<String, Object> linkGoogle(@RequestBody Map<String, String> body) {
        User me = me();
        GoogleSignInService.Identity g = google.verify(get(body, "idToken"));
        linkToMe(me, new Who(Provider.GOOGLE, g.googleId(), g.email(), g.emailVerified(), null), null);
        me.setGoogleId(g.googleId());
        return methodsOf(me);
    }

    @DeleteMapping("/apple/link")
    public Map<String, Object> unlinkApple() {
        User me = me();
        if (me.getAppleId() != null) {
            mustKeepAWayIn(me, Provider.APPLE);
            apple.revoke(me.getAppleRefreshToken(), me.getAppleClientId());
            userService.unlinkApple(me.getId());
            me.setAppleId(null);
        }
        return methodsOf(me);
    }

    @DeleteMapping("/google/link")
    public Map<String, Object> unlinkGoogle() {
        User me = me();
        if (me.getGoogleId() != null) {
            mustKeepAWayIn(me, Provider.GOOGLE);
            userService.unlinkGoogle(me.getId());
            me.setGoogleId(null);
        }
        return methodsOf(me);
    }

    // ------------------------------------------------------------------

    private User linkedTo(Who who) {
        return (who.provider() == Provider.APPLE ? userService.findByAppleId(who.id()) : userService.findByGoogleId(who.id()))
            .orElse(null);
    }

    private static String providerId(User user, Provider provider) {
        return provider == Provider.APPLE ? user.getAppleId() : user.getGoogleId();
    }

    private void link(User user, Who who, String appleRefreshToken) {
        if (who.provider() == Provider.APPLE) {
            userService.linkApple(user.getId(), who.id(), appleRefreshToken, who.appleClientId());
        } else {
            userService.linkGoogle(user.getId(), who.id());
        }
    }

    private void linkToMe(User me, Who who, String appleRefreshToken) {
        User other = linkedTo(who);
        if (other != null && !other.getId().equals(me.getId())) {
            throw new SaleException(HttpStatus.CONFLICT, "That " + who.provider().label + " account is already used by another FeatureMe account.");
        }
        link(me, who, appleRefreshToken);
        // Logged in and Apple / Google confirms the same email: now we know it's theirs too
        if (!me.isEmailConfirmed() && who.emailVerified() && who.email() != null && who.email().equalsIgnoreCase(me.getEmail())) {
            userService.confirmEmail(me.getId());
        }
    }

    /** Removing this way to sign in must leave another one (a password, or the other provider) */
    private static void mustKeepAWayIn(User me, Provider removing) {
        boolean other = removing == Provider.APPLE ? me.getGoogleId() != null : me.getAppleId() != null;
        if (me.isNoPassword() && !other) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Set a password first, so you can still log in.");
        }
    }

    private static Map<String, Object> methodsOf(User me) {
        Map<String, Object> result = new HashMap<>();
        result.put("apple", me.getAppleId() != null);
        result.put("google", me.getGoogleId() != null);
        result.put("password", !me.isNoPassword());
        result.put("email", me.getEmail());
        return result;
    }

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
        if (launchGate != null) launchGate.requireCanLogIn(user, Instant.now());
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
