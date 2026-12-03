package Feat.FeatureMe.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import Feat.FeatureMe.Service.ModerationGate;

@DisplayName("What banned and timed-out accounts can still do")
class ModerationFilterTest {

    private static final ModerationGate.Restriction BANNED = new ModerationGate.Restriction(true, null);
    private static final ModerationGate.Restriction TIMED_OUT = new ModerationGate.Restriction(false, Instant.now().plusSeconds(600));

    private static boolean allowed(ModerationGate.Restriction r, String method, String path) {
        return ModerationFilter.allowed(r, new MockHttpServletRequest(method, path));
    }

    @Test
    @DisplayName("banned: only 'who am I' (so the apps log out) and logging out")
    void banned() {
        assertThat(allowed(BANNED, "GET", "/api/user/me")).isTrue();
        assertThat(allowed(BANNED, "POST", "/api/user/auth/logout")).isTrue();
        assertThat(allowed(BANNED, "GET", "/api/posts/get/all")).isFalse();
        assertThat(allowed(BANNED, "GET", "/api/purchases/download/p1")).isFalse();
        assertThat(allowed(BANNED, "POST", "/api/posts/create")).isFalse();
    }

    @Test
    @DisplayName("timed out: can look around, can't post, comment, like, follow, message or buy")
    void timedOut() {
        assertThat(allowed(TIMED_OUT, "GET", "/api/posts/get/all")).isTrue();
        assertThat(allowed(TIMED_OUT, "GET", "/api/purchases/download/p1")).isTrue();
        assertThat(allowed(TIMED_OUT, "POST", "/api/posts/view/p1")).isTrue();
        assertThat(allowed(TIMED_OUT, "POST", "/api/user/auth/logout")).isTrue();
        assertThat(allowed(TIMED_OUT, "POST", "/api/reports")).isTrue();
        assertThat(allowed(TIMED_OUT, "POST", "/api/blocks/troll")).isTrue();
        assertThat(allowed(TIMED_OUT, "DELETE", "/api/blocks/troll")).isTrue();
        assertThat(allowed(BANNED, "POST", "/api/reports")).isFalse();
        assertThat(allowed(TIMED_OUT, "POST", "/api/posts/create")).isFalse();
        assertThat(allowed(TIMED_OUT, "POST", "/api/posts/add/comment/p1")).isFalse();
        assertThat(allowed(TIMED_OUT, "PUT", "/api/user/update")).isFalse();
        assertThat(allowed(TIMED_OUT, "DELETE", "/api/posts/delete/p1")).isFalse();
        assertThat(allowed(TIMED_OUT, "POST", "/api/purchases/checkout/p1")).isFalse();
    }

    @Test
    @DisplayName("the gate forgets timeouts once they end, and keys emails case-insensitively")
    void gate() {
        ModerationGate gate = new ModerationGate(null);
        Instant now = Instant.parse("2026-12-02T12:00:00Z");
        gate.set("Fan@Example.com", new ModerationGate.Restriction(false, now.plusSeconds(60)));
        assertThat(gate.restrictionFor("fan@example.com", now)).isNotNull();
        assertThat(gate.restrictionFor("fan@example.com", now.plusSeconds(61))).isNull();
        gate.set("fan@example.com", BANNED);
        assertThat(gate.restrictionFor("FAN@example.com", now.plusSeconds(999_999))).isNotNull();
        gate.set("fan@example.com", null);
        assertThat(gate.restrictionFor("fan@example.com", now)).isNull();
    }
}
