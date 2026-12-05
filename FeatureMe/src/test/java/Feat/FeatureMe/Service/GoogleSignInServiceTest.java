package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigInteger;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

@DisplayName("Sign in with Google: checking Google's token")
class GoogleSignInServiceTest {

    private static final String IOS = "123-ios.apps.googleusercontent.com";
    private static final String WEB = "123-web.apps.googleusercontent.com";

    private KeyPair googleKey;
    private HttpClient http;
    private GoogleSignInService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        googleKey = Keys.keyPairFor(SignatureAlgorithm.RS256);
        http = mock(HttpClient.class);
        service = new GoogleSignInService(IOS, WEB, http);
        RSAPublicKey pub = (RSAPublicKey) googleKey.getPublic();
        String jwks = "{\"keys\":[{\"kty\":\"RSA\",\"kid\":\"g1\",\"n\":\"" + b64(pub.getModulus())
            + "\",\"e\":\"" + b64(pub.getPublicExponent()) + "\"}]}";
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(jwks);
        doReturn(response).when(http).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    private static String b64(BigInteger n) {
        byte[] bytes = n.toByteArray();
        if (bytes[0] == 0) bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String token(Map<String, Object> changes) {
        Claims claims = Jwts.claims();
        claims.setIssuer("https://accounts.google.com");
        claims.setAudience(IOS);
        claims.setSubject("10987654321");
        claims.setExpiration(Date.from(Instant.now().plusSeconds(600)));
        claims.put("email", "Jane@Gmail.com");
        claims.put("email_verified", true);
        claims.putAll(changes);
        return Jwts.builder().setHeaderParam("kid", "g1").setClaims(claims)
            .signWith(googleKey.getPrivate(), SignatureAlgorithm.RS256).compact();
    }

    @Test
    @DisplayName("real tokens for the app or the website say who it is")
    void valid() {
        GoogleSignInService.Identity who = service.verify(token(Map.of()));
        assertThat(who.googleId()).isEqualTo("10987654321");
        assertThat(who.email()).isEqualTo("jane@gmail.com");
        assertThat(who.emailVerified()).isTrue();
        assertThat(service.verify(token(Map.of("aud", WEB, "iss", "accounts.google.com"))).clientId()).isEqualTo(WEB);
    }

    @Test
    @DisplayName("tokens for another app, from elsewhere, expired or forged are refused")
    void refused() {
        assertThatThrownBy(() -> service.verify(token(Map.of("aud", "someone-else"))))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThatThrownBy(() -> service.verify(token(Map.of("iss", "https://evil.example")))).isInstanceOf(SaleException.class);
        assertThatThrownBy(() -> service.verify(token(Map.of("exp", new Date(System.currentTimeMillis() - 3_600_000)))))
            .isInstanceOf(SaleException.class);
        KeyPair forger = Keys.keyPairFor(SignatureAlgorithm.RS256);
        String forged = Jwts.builder().setHeaderParam("kid", "g1").setIssuer("https://accounts.google.com").setAudience(IOS)
            .setSubject("1").setExpiration(Date.from(Instant.now().plusSeconds(600)))
            .signWith(forger.getPrivate(), SignatureAlgorithm.RS256).compact();
        assertThatThrownBy(() -> service.verify(forged)).isInstanceOf(SaleException.class);
    }

    @Test
    @DisplayName("until the client IDs are set, Google sign-in says it isn't available")
    void notSetUp() {
        GoogleSignInService off = new GoogleSignInService("", "", http);
        assertThat(off.webClientId()).isEmpty();
        assertThatThrownBy(() -> off.verify(token(Map.of())))
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
