package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

@DisplayName("Hardening: profile links and logins made before a password change")
class SecurityHardeningTest {

    @Test
    @DisplayName("profile links: web addresses only, bare ones get https://")
    void profileLinks() {
        assertThat(UserService.webLink("https://instagram.com/me")).isEqualTo("https://instagram.com/me");
        assertThat(UserService.webLink("http://site.com")).isEqualTo("http://site.com");
        assertThat(UserService.webLink("instagram.com/me")).isEqualTo("https://instagram.com/me");
        assertThat(UserService.webLink("site.com:8080/x")).isEqualTo("https://site.com:8080/x");
        assertThat(UserService.webLink("javascript:alert(1)")).isNull();
        assertThat(UserService.webLink("JavaScript:alert(document.cookie)")).isNull();
        assertThat(UserService.webLink("data:text/html,<script>x</script>")).isNull();
        assertThat(UserService.webLink("vbscript:x")).isNull();
        assertThat(UserService.webLink("https://a.com/\"><img src=x>")).isNull();
        assertThat(UserService.webLink("not a link")).isNull();
    }

    @Test
    @DisplayName("after a password change, older logins stop working and new ones work")
    void sessions() {
        SessionGate gate = new SessionGate(mock(MongoTemplate.class));
        Instant before = Instant.now().minusSeconds(60);
        assertThat(gate.isCurrent("jane@example.com", before)).isTrue(); // no change yet

        Instant cutoff = gate.endOlderSessions("u1", "Jane@Example.com");
        assertThat(gate.isCurrent("jane@example.com", before)).isFalse();
        assertThat(gate.isCurrent("JANE@example.com", cutoff)).isTrue(); // the fresh login, same second
        assertThat(gate.isCurrent("jane@example.com", cutoff.plusSeconds(5))).isTrue();
        assertThat(gate.isCurrent("jane@example.com", null)).isFalse();
        assertThat(gate.isCurrent("someone@else.com", before)).isTrue();
    }
}
