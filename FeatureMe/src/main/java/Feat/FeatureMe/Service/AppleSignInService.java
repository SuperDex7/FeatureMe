package Feat.FeatureMe.Service;

import java.math.BigInteger;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwsHeader;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.SigningKeyResolverAdapter;

/**
 * Sign in with Apple.
 *
 * The app (or the website) shows Apple's sign-in, and Apple gives it an
 * identity token: a JWT signed by Apple saying who this is (a permanent
 * Apple user id, "sub", and usually their email). {@link #verify} checks it
 * really came from Apple and was made for FeatureMe, which is all logging in
 * needs.
 *
 * Apple also gives a one-time authorization code. Exchanging it
 * ({@link #refreshToken}) gets a refresh token, kept only so the link can be
 * revoked when the account is deleted, which Apple requires. That needs the
 * Sign in with Apple key from the Apple Developer site
 * (APPLE_SIGNIN_TEAM_ID, APPLE_SIGNIN_KEY_ID, APPLE_SIGNIN_PRIVATE_KEY);
 * without it, signing in still works and revoking is skipped.
 */
@Service
public class AppleSignInService {

    static final String ISSUER = "https://appleid.apple.com";
    private static final URI KEYS = URI.create("https://appleid.apple.com/auth/keys");
    private static final URI TOKEN = URI.create("https://appleid.apple.com/auth/token");
    private static final URI REVOKE = URI.create("https://appleid.apple.com/auth/revoke");
    private static final Duration KEYS_KEPT = Duration.ofHours(12);
    private static final Duration KEYS_REFETCH_GAP = Duration.ofMinutes(1);

    /** Who Apple says this is */
    public record Identity(String appleId, String email, boolean emailVerified, boolean privateEmail, String clientId) { }

    private final List<String> clientIds;
    private final String servicesId;
    private final String teamId;
    private final String keyId;
    private final String privateKey;
    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();

    private volatile Map<String, PublicKey> appleKeys = Map.of();
    private volatile Instant keysFetchedAt = Instant.EPOCH;

    @Autowired
    public AppleSignInService(
            @Value("${apple.bundle-id:com.featureme.app}") String bundleId,
            @Value("${apple.signin.services-id:}") String servicesId,
            @Value("${apple.signin.team-id:}") String teamId,
            @Value("${apple.signin.key-id:}") String keyId,
            @Value("${apple.signin.private-key:}") String privateKey) {
        this(bundleId, servicesId, teamId, keyId, privateKey,
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
    }

    AppleSignInService(String bundleId, String servicesId, String teamId, String keyId, String privateKey, HttpClient http) {
        // The app signs in as the bundle id; the website as the Services ID
        this.clientIds = Arrays.asList(bundleId, servicesId).stream()
            .filter(s -> s != null && !s.isBlank()).map(String::trim).distinct().toList();
        this.servicesId = trim(servicesId);
        this.teamId = trim(teamId);
        this.keyId = trim(keyId);
        // Accept the .p8 file's contents as is, or with \n written out (one-line env vars)
        this.privateKey = trim(privateKey).replace("\\n", "\n");
        this.http = http;
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }

    /** The website's sign-in id (the Services ID), or "" while it isn't set up */
    public String webClientId() {
        return servicesId;
    }

    /** Whether tokens can be exchanged and revoked (the Sign in with Apple key is set) */
    public boolean canRevoke() {
        return !teamId.isEmpty() && !keyId.isEmpty() && !privateKey.isEmpty();
    }

    // ------------------------------------------------------------------
    // Checking who it is
    // ------------------------------------------------------------------

    /** Checks Apple's identity token. Throws 401 if it isn't a valid, current one for FeatureMe. */
    public Identity verify(String identityToken) {
        if (identityToken == null || identityToken.isBlank()) {
            throw new SaleException(HttpStatus.BAD_REQUEST, "Apple didn't send a sign-in token. Try again.");
        }
        Claims claims;
        try {
            claims = Jwts.parserBuilder()
                .requireIssuer(ISSUER)
                .setAllowedClockSkewSeconds(60)
                .setSigningKeyResolver(new SigningKeyResolverAdapter() {
                    @Override
                    public Key resolveSigningKey(@SuppressWarnings("rawtypes") JwsHeader header, Claims body) {
                        return appleKey(header.getKeyId());
                    }
                })
                .build()
                .parseClaimsJws(identityToken.trim())
                .getBody();
        } catch (SaleException e) {
            throw e;
        } catch (Exception e) {
            throw new SaleException(HttpStatus.UNAUTHORIZED, "Apple sign-in didn't work. Try again.");
        }
        String audience = claims.getAudience();
        if (audience == null || !clientIds.contains(audience)) {
            throw new SaleException(HttpStatus.UNAUTHORIZED, "Apple sign-in didn't work. Try again.");
        }
        String appleId = claims.getSubject();
        if (appleId == null || appleId.isBlank()) {
            throw new SaleException(HttpStatus.UNAUTHORIZED, "Apple sign-in didn't work. Try again.");
        }
        String email = claims.get("email", String.class);
        return new Identity(appleId, email == null || email.isBlank() ? null : email.trim().toLowerCase(),
            isTrue(claims.get("email_verified")), isTrue(claims.get("is_private_email")), audience);
    }

    /** Apple sends these as true or "true" */
    private static boolean isTrue(Object value) {
        return Boolean.TRUE.equals(value) || "true".equals(value);
    }

    /** Apple's public key with this id; Apple rotates them, so an unknown id refetches the list */
    PublicKey appleKey(String kid) {
        PublicKey key = appleKeys.get(kid);
        Instant now = Instant.now();
        boolean stale = keysFetchedAt.plus(KEYS_KEPT).isBefore(now);
        boolean mayRefetch = keysFetchedAt.plus(KEYS_REFETCH_GAP).isBefore(now);
        if ((key == null || stale) && mayRefetch) {
            synchronized (this) {
                if (keysFetchedAt.plus(KEYS_REFETCH_GAP).isBefore(Instant.now())) {
                    try {
                        appleKeys = fetchKeys();
                        keysFetchedAt = Instant.now();
                    } catch (Exception e) {
                        System.err.println("Couldn't fetch Apple's sign-in keys: " + e.getMessage());
                    }
                }
            }
            key = appleKeys.get(kid);
        }
        if (key == null) throw new SaleException(HttpStatus.SERVICE_UNAVAILABLE, "Couldn't reach Apple. Try again in a minute.");
        return key;
    }

    private Map<String, PublicKey> fetchKeys() throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(KEYS).timeout(Duration.ofSeconds(10)).GET().build(),
            HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw new IllegalStateException("Apple returned " + response.statusCode());
        return parseKeys(response.body());
    }

    /** Apple's JWKS: RSA keys as base64url modulus and exponent */
    static Map<String, PublicKey> parseKeys(String jwks) throws Exception {
        Map<String, PublicKey> keys = new HashMap<>();
        KeyFactory rsa = KeyFactory.getInstance("RSA");
        for (JsonNode k : new ObjectMapper().readTree(jwks).path("keys")) {
            if (!"RSA".equals(k.path("kty").asText())) continue;
            BigInteger n = new BigInteger(1, Base64.getUrlDecoder().decode(k.path("n").asText()));
            BigInteger e = new BigInteger(1, Base64.getUrlDecoder().decode(k.path("e").asText()));
            keys.put(k.path("kid").asText(), rsa.generatePublic(new RSAPublicKeySpec(n, e)));
        }
        return keys;
    }

    // ------------------------------------------------------------------
    // Keeping the link revocable (Apple requires revoking on account deletion)
    // ------------------------------------------------------------------

    /** Exchanges the one-time code for a refresh token; null if it can't (no key set, bad code) */
    public String refreshToken(String authorizationCode, String clientId) {
        if (!canRevoke() || authorizationCode == null || authorizationCode.isBlank() || clientId == null) return null;
        try {
            Map<String, String> form = new LinkedHashMap<>();
            form.put("client_id", clientId);
            form.put("client_secret", clientSecret(clientId));
            form.put("code", authorizationCode.trim());
            form.put("grant_type", "authorization_code");
            HttpResponse<String> response = postForm(TOKEN, form);
            if (response.statusCode() / 100 != 2) {
                System.err.println("Apple token exchange returned " + response.statusCode());
                return null;
            }
            String token = json.readTree(response.body()).path("refresh_token").asText("");
            return token.isEmpty() ? null : token;
        } catch (Exception e) {
            System.err.println("Apple token exchange failed: " + e.getMessage());
            return null;
        }
    }

    /** Tells Apple this account no longer uses Sign in with Apple. False if it couldn't. */
    public boolean revoke(String refreshToken, String clientId) {
        if (!canRevoke() || refreshToken == null || refreshToken.isBlank() || clientId == null) return false;
        try {
            Map<String, String> form = new LinkedHashMap<>();
            form.put("client_id", clientId);
            form.put("client_secret", clientSecret(clientId));
            form.put("token", refreshToken);
            form.put("token_type_hint", "refresh_token");
            HttpResponse<String> response = postForm(REVOKE, form);
            if (response.statusCode() / 100 != 2) {
                System.err.println("Apple revoke returned " + response.statusCode());
                return false;
            }
            return true;
        } catch (Exception e) {
            System.err.println("Apple revoke failed: " + e.getMessage());
            return false;
        }
    }

    private HttpResponse<String> postForm(URI uri, Map<String, String> form) throws Exception {
        String body = form.entrySet().stream()
            .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
            .collect(Collectors.joining("&"));
        return http.send(HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Apple's "client secret": a short JWT signed with the Sign in with Apple key (ES256) */
    String clientSecret(String clientId) throws Exception {
        Instant now = Instant.now();
        return Jwts.builder()
            .setHeaderParam("kid", keyId)
            .setIssuer(teamId)
            .setIssuedAt(Date.from(now))
            .setExpiration(Date.from(now.plus(Duration.ofMinutes(5))))
            .setAudience(ISSUER)
            .setSubject(clientId)
            .signWith(signingKey(), SignatureAlgorithm.ES256)
            .compact();
    }

    private PrivateKey signingKey() throws Exception {
        String base64 = privateKey
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replaceAll("\\s", "");
        return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }
}
