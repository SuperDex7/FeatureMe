package Feat.FeatureMe.Service;

import java.math.BigInteger;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * A sign-in provider's public keys (Apple's or Google's JWKS), used to check
 * the signature on their ID tokens. Kept for 12 hours; providers rotate keys,
 * so an unknown key id fetches the list again (at most once a minute).
 */
class SigningKeys {

    private static final Duration KEPT = Duration.ofHours(12);
    private static final Duration REFETCH_GAP = Duration.ofMinutes(1);

    private final URI url;
    private final String provider;
    private final HttpClient http;
    private volatile Map<String, PublicKey> keys = Map.of();
    private volatile Instant fetchedAt = Instant.EPOCH;

    SigningKeys(URI url, String provider, HttpClient http) {
        this.url = url;
        this.provider = provider;
        this.http = http;
    }

    PublicKey key(String kid) {
        PublicKey key = keys.get(kid);
        Instant now = Instant.now();
        boolean stale = fetchedAt.plus(KEPT).isBefore(now);
        if ((key == null || stale) && fetchedAt.plus(REFETCH_GAP).isBefore(now)) {
            synchronized (this) {
                if (fetchedAt.plus(REFETCH_GAP).isBefore(Instant.now())) {
                    try {
                        keys = fetch();
                        fetchedAt = Instant.now();
                    } catch (Exception e) {
                        System.err.println("Couldn't fetch " + provider + "'s sign-in keys: " + e.getMessage());
                    }
                }
            }
            key = keys.get(kid);
        }
        if (key == null) throw new SaleException(HttpStatus.SERVICE_UNAVAILABLE, "Couldn't reach " + provider + ". Try again in a minute.");
        return key;
    }

    private Map<String, PublicKey> fetch() throws Exception {
        HttpResponse<String> response = http.send(HttpRequest.newBuilder(url).timeout(Duration.ofSeconds(10)).GET().build(),
            HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw new IllegalStateException(provider + " returned " + response.statusCode());
        return parse(response.body());
    }

    /** A JWKS: RSA keys as base64url modulus and exponent */
    static Map<String, PublicKey> parse(String jwks) throws Exception {
        Map<String, PublicKey> result = new HashMap<>();
        KeyFactory rsa = KeyFactory.getInstance("RSA");
        for (JsonNode k : new ObjectMapper().readTree(jwks).path("keys")) {
            if (!"RSA".equals(k.path("kty").asText())) continue;
            BigInteger n = new BigInteger(1, Base64.getUrlDecoder().decode(k.path("n").asText()));
            BigInteger e = new BigInteger(1, Base64.getUrlDecoder().decode(k.path("e").asText()));
            result.put(k.path("kid").asText(), rsa.generatePublic(new RSAPublicKeySpec(n, e)));
        }
        return result;
    }
}
