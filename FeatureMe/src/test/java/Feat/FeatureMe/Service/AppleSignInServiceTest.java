package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigInteger;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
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

@DisplayName("Sign in with Apple: checking Apple's token")
class AppleSignInServiceTest {

    private static final String BUNDLE = "com.featureme.app";
    private static final String WEB = "co.featureme.web";

    private KeyPair apple;
    private HttpClient http;
    private AppleSignInService service;

    @BeforeEach
    void setUp() throws Exception {
        apple = Keys.keyPairFor(SignatureAlgorithm.RS256);
        http = mock(HttpClient.class);
        service = new AppleSignInService(BUNDLE, WEB, "", "", "", http);
        answer(200, jwks("key1", (RSAPublicKey) apple.getPublic()));
    }

    private static String b64(BigInteger n) {
        byte[] bytes = n.toByteArray();
        if (bytes[0] == 0) bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String jwks(String kid, RSAPublicKey key) {
        return "{\"keys\":[{\"kty\":\"RSA\",\"kid\":\"" + kid + "\",\"use\":\"sig\",\"alg\":\"RS256\",\"n\":\""
            + b64(key.getModulus()) + "\",\"e\":\"" + b64(key.getPublicExponent()) + "\"}]}";
    }

    @SuppressWarnings("unchecked")
    private void answer(int status, String body) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        doReturn(response).when(http).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    private String token(Map<String, Object> changes) {
        Claims claims = Jwts.claims();
        claims.setIssuer("https://appleid.apple.com");
        claims.setAudience(BUNDLE);
        claims.setSubject("001234.abcd");
        claims.setIssuedAt(new Date());
        claims.setExpiration(Date.from(Instant.now().plusSeconds(600)));
        claims.put("email", "Jane@Example.com");
        claims.put("email_verified", "true");
        claims.putAll(changes);
        return Jwts.builder().setHeaderParam("kid", "key1").setClaims(claims)
            .signWith(apple.getPrivate(), SignatureAlgorithm.RS256).compact();
    }

    @Test
    @DisplayName("a real token for the app says who it is")
    void valid() {
        AppleSignInService.Identity who = service.verify(token(Map.of()));
        assertThat(who.appleId()).isEqualTo("001234.abcd");
        assertThat(who.email()).isEqualTo("jane@example.com");
        assertThat(who.emailVerified()).isTrue();
        assertThat(who.privateEmail()).isFalse();
        assertThat(who.clientId()).isEqualTo(BUNDLE);
    }

    @Test
    @DisplayName("the website's Services ID is accepted too; a hidden email is flagged")
    void website() {
        AppleSignInService.Identity who = service.verify(token(Map.of("aud", WEB,
            "email", "x1y2@privaterelay.appleid.com", "is_private_email", true)));
        assertThat(who.clientId()).isEqualTo(WEB);
        assertThat(who.privateEmail()).isTrue();
    }

    @Test
    @DisplayName("tokens for another app, from someone else, expired, or signed by someone else are refused")
    void refused() throws Exception {
        assertThatThrownBy(() -> service.verify(token(Map.of("aud", "com.other.app")))).isInstanceOf(SaleException.class)
            .extracting(e -> ((SaleException) e).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThatThrownBy(() -> service.verify(token(Map.of("iss", "https://evil.example")))).isInstanceOf(SaleException.class);
        assertThatThrownBy(() -> service.verify(token(Map.of("exp", new Date(System.currentTimeMillis() - 3_600_000)))))
            .isInstanceOf(SaleException.class);

        KeyPair forger = Keys.keyPairFor(SignatureAlgorithm.RS256);
        String forged = Jwts.builder().setHeaderParam("kid", "key1").setIssuer("https://appleid.apple.com")
            .setAudience(BUNDLE).setSubject("001234.abcd").setExpiration(Date.from(Instant.now().plusSeconds(600)))
            .signWith(forger.getPrivate(), SignatureAlgorithm.RS256).compact();
        assertThatThrownBy(() -> service.verify(forged)).isInstanceOf(SaleException.class);
        assertThatThrownBy(() -> service.verify("not a token")).isInstanceOf(SaleException.class);
        assertThatThrownBy(() -> service.verify(null)).isInstanceOf(SaleException.class);
    }

    @Test
    @DisplayName("Apple's keys are fetched once and reused")
    void keysCached() throws Exception {
        service.verify(token(Map.of()));
        service.verify(token(Map.of()));
        verify(http, times(1)).send(any(HttpRequest.class), any());
    }

    @Test
    @DisplayName("without the Sign in with Apple key, nothing is exchanged or revoked (signing in still works)")
    void noKey() throws Exception {
        assertThat(service.canRevoke()).isFalse();
        assertThat(service.refreshToken("code", BUNDLE)).isNull();
        assertThat(service.revoke("refresh", BUNDLE)).isFalse();
        verify(http, never()).send(any(HttpRequest.class), any());
    }

    @Test
    @DisplayName("with the key: the client secret is signed for Apple, and revoking posts the token")
    void withKey() throws Exception {
        KeyPairGenerator ec = KeyPairGenerator.getInstance("EC");
        ec.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"));
        KeyPair key = ec.generateKeyPair();
        String p8 = "-----BEGIN PRIVATE KEY-----\\n"
            + Base64.getEncoder().encodeToString(key.getPrivate().getEncoded()) + "\\n-----END PRIVATE KEY-----";
        AppleSignInService withKey = new AppleSignInService(BUNDLE, "", "TEAM123", "KEY123", p8, http);
        assertThat(withKey.canRevoke()).isTrue();

        Claims secret = Jwts.parserBuilder().setSigningKey(key.getPublic()).build()
            .parseClaimsJws(withKey.clientSecret(BUNDLE)).getBody();
        assertThat(secret.getIssuer()).isEqualTo("TEAM123");
        assertThat(secret.getSubject()).isEqualTo(BUNDLE);
        assertThat(secret.getAudience()).isEqualTo("https://appleid.apple.com");

        answer(200, "{\"refresh_token\":\"r1\"}");
        assertThat(withKey.refreshToken("code", BUNDLE)).isEqualTo("r1");
        answer(200, "");
        assertThat(withKey.revoke("r1", BUNDLE)).isTrue();
        answer(400, "{\"error\":\"invalid_grant\"}");
        assertThat(withKey.refreshToken("used-code", BUNDLE)).isNull();
    }
}
