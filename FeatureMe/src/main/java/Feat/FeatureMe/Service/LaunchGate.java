package Feat.FeatureMe.Service;

import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import Feat.FeatureMe.Entity.User;

/**
 * Before launch (LAUNCH_AT), FeatureMe is closed: the website and the app show a
 * countdown, and only admins (ADMIN_USER_IDS) and early-access accounts
 * (EARLY_ACCESS_USER_IDS, e.g. a demo account for App Review) can log in or use
 * anything. People can still sign up: that reserves their username, and they're
 * emailed when it opens (LaunchEmailService). At LAUNCH_AT it opens by itself; no app update needed.
 * An empty LAUNCH_AT means open.
 */
@Component
public class LaunchGate {

    private final Instant launchAt;
    private final Set<String> earlyIds;
    private final AdminAccess admins;
    private final UserService users;

    public LaunchGate(@Value("${launch.at:}") String launchAt, @Value("${launch.early-access-ids:}") String earlyIds,
            AdminAccess admins, UserService users) {
        this.launchAt = launchAt == null || launchAt.isBlank() ? null : Instant.parse(launchAt.trim());
        this.earlyIds = Arrays.stream(earlyIds.split(",")).map(String::trim).filter(s -> !s.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
        this.admins = admins;
        this.users = users;
    }

    public Instant launchAt() {
        return launchAt;
    }

    public boolean isOpen(Instant now) {
        return launchAt == null || !now.isBefore(launchAt);
    }

    /** Admins and early-access accounts can use FeatureMe before launch */
    public boolean canEnter(User user, Instant now) {
        return isOpen(now) || admins.isAdmin(user) || (user != null && user.getId() != null && earlyIds.contains(user.getId()));
    }

    /** For the login filter: the logged-in name is a username or email */
    public boolean canEnter(String usernameOrEmail, Instant now) {
        if (isOpen(now)) return true;
        return usernameOrEmail != null && canEnter(users.findByUsernameOrEmail(usernameOrEmail).orElse(null), now);
    }

    /** e.g. "FeatureMe opens Monday, December 7 at 12:00 PM Central. See you then!" (follows LAUNCH_AT) */
    public String message() {
        if (launchAt == null) return "FeatureMe is open.";
        String when = java.time.format.DateTimeFormatter.ofPattern("EEEE, MMMM d 'at' h:mm a", java.util.Locale.US)
            .withZone(java.time.ZoneId.of("America/Chicago")).format(launchAt);
        return "FeatureMe opens " + when + " Central. See you then!";
    }

    /** Logging in before launch: only admins and early-access accounts */
    public void requireCanLogIn(User user, Instant now) {
        if (!canEnter(user, now)) throw new SaleException(HttpStatus.FORBIDDEN, message());
    }

    /** Signing up now only reserves the name: no login until launch (admins/early access aside) */
    public boolean reservesOnly(User created, Instant now) {
        return !canEnter(created, now);
    }
}
