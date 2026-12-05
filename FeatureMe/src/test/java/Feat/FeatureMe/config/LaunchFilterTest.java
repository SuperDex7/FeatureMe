package Feat.FeatureMe.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

@DisplayName("What stays reachable before launch")
class LaunchFilterTest {

    private static boolean open(String method, String path) {
        return LaunchFilter.alwaysOpen(new MockHttpServletRequest(method, path));
    }

    @Test
    @DisplayName("launch time, logging in, password resets and webhooks; nothing else")
    void alwaysOpen() {
        assertThat(open("GET", "/api/launch")).isTrue();
        assertThat(open("POST", "/api/user/auth/login")).isTrue();
        assertThat(open("POST", "/api/user/auth/forgot-password")).isTrue();
        assertThat(open("POST", "/api/payment/webhook")).isTrue();
        assertThat(open("POST", "/api/payment/apple-webhook")).isTrue();
        assertThat(open("OPTIONS", "/api/posts/get/all")).isTrue();
        assertThat(open("GET", "/api/posts/get/all")).isFalse();
        assertThat(open("GET", "/api/user/me")).isFalse();
        assertThat(open("POST", "/api/bug-reports")).isFalse();
    }
}
