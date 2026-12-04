package Feat.FeatureMe.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.security.Key;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SigningKeyResolverAdapter;

/**
 * Sign in with Google. The app (Google's iOS sign-in) and the website
 * (Google's "Sign in with Google" button) get an ID token: a JWT signed by
 * Google saying who this is ("sub", Google's permanent id, plus their email).
 * {@link #verify} checks it came from Google and was made for FeatureMe's
 * iOS or web client ID (GOOGLE_SIGNIN_IOS_CLIENT_ID, GOOGLE_SIGNIN_WEB_CLIENT_ID
 * from Google Cloud). Unlike Apple, nothing needs revoking on account deletion.
 */
@Service
public class GoogleSignInService {

    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    private static final URI KEYS = URI.create("https://www.googleapis.com/oauth2/v3/certs");

    /** Who Google says this is */
    public record Identity(String googleId, String email, boolean emailVerified, String clientId) { }

    private final String iosClientId;
    private final String webClientId;
    private final List<String> clientIds;
    private final SigningKeys googleKeys;

    @Autowired
    public GoogleSignInService(
            @Value("${google.signin.ios-client-id:}") String iosClientId,
            @Value("${google.signin.web-client-id:}") String webClientId) {
        this(iosClientId, webClientId, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    GoogleSignInService(String iosClientId, String webClientId, HttpClient http) {
        this.iosClientId = iosClientId == null ? "" : iosClientId.trim();
        this.webClientId = webClientId == null ? "" : webClientId.trim();
        this.clientIds = Arrays.asList(this.iosClientId, this.webClientId).stream().filter(s -> !s.isEmpty()).distinct().toList();
        this.googleKeys = new SigningKeys(KEYS, "Google", http);
    }

    /** The website's Google client ID, or "" while it isn't set up (button hidden) */
    public String webClientId() {
        return webClientId;
    }

    /** The app's Google client ID, or "" while it isn't set up (button hidden) */
    public String iosClientId() {
        return iosClientId;
    }

    /** Checks Google's ID token. Throws 401 if it isn't a valid, current one for FeatureMe. */
    public Identity verify(String idToken) {
        if (idToken == null || idToken.isBlank()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Google didn't send a sign-in token. Try again.");
        }
        if (clientIds.isEmpty()) {
            throw new SaleException(HttpStatus.SERVICE_UNAVAILABLE, "Sign in with Google isn't available yet.");
        }
        Claims claims;
        try {
            claims = Jwts.parserBuilder()
                .setAllowedClockSkewSeconds(60)
                .setSigningKeyResolver(new SigningKeyResolverAdapter() {
                    @Override
                    public Key resolveSigningKey(@SuppressWarnings("rawtypes") JwsHeader header, Claims body) {
                        return googleKeys.key(header.getKeyId());
                    }
                })
                .build()
                .parseClaimsJws(idToken.trim())
                .getBody();
        } catch (SaleException e) {
            throw e;
        } catch (Exception e) {
            throw new SaleException(HttpStatus.UNAUTHORIZED, "Google sign-in didn't work. Try again.");
        }
        String audience = claims.getAudience();
        String googleId = claims.getSubject();
        if (!ISSUERS.contains(claims.getIssuer()) || audience == null || !clientIds.contains(audience)
                || googleId == null || googleId.isBlank()) {
            throw new SaleException(HttpStatus.UNAUTHORIZED, "Google sign-in didn't work. Try again.");
        }
        String email = claims.get("email", String.class);
        Object verified = claims.get("email_verified");
        return new Identity(googleId, email == null || email.isBlank() ? null : email.trim().toLowerCase(),
            Boolean.TRUE.equals(verified) || "true".equals(verified), audience);
    }
}
