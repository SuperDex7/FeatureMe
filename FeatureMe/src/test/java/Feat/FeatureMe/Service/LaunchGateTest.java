package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import Feat.FeatureMe.Entity.User;

@DisplayName("Before launch only admins and early-access accounts get in")
class LaunchGateTest {

    private static final Instant LAUNCH = Instant.parse("2026-12-07T18:00:00Z");
    private static final Instant BEFORE = LAUNCH.minusSeconds(60);
    private static final Instant AFTER = LAUNCH.plusSeconds(1);

    private final LaunchGate gate = new LaunchGate(LAUNCH.toString(), "reviewer-id", new AdminAccess("boss-id"), mock(UserService.class));

    private static User user(String id) {
        User u = new User();
        u.setId(id);
        return u;
    }

    @Test
    @DisplayName("before launch: admins and early access can log in; anyone else signing up only reserves the name")
    void beforeLaunch() {
        assertThat(gate.isOpen(BEFORE)).isFalse();
        assertThat(gate.canEnter(user("boss-id"), BEFORE)).isTrue();
        assertThat(gate.canEnter(user("reviewer-id"), BEFORE)).isTrue();
        assertThat(gate.canEnter(user("someone"), BEFORE)).isFalse();
        assertThat(gate.canEnter((User) null, BEFORE)).isFalse();
        assertThatThrownBy(() -> gate.requireCanLogIn(user("someone"), BEFORE)).isInstanceOf(SaleException.class)
            .hasMessage("FeatureMe opens Monday, December 7 at 12:00 PM Central. See you then!");
        assertThat(gate.reservesOnly(user("someone"), BEFORE)).isTrue();
        assertThat(gate.reservesOnly(user("reviewer-id"), BEFORE)).isFalse();
    }

    @Test
    @DisplayName("from the launch time on, everyone, with no restart or app update")
    void afterLaunch() {
        assertThat(gate.isOpen(LAUNCH)).isTrue();
        assertThat(gate.canEnter(user("someone"), AFTER)).isTrue();
        gate.requireCanLogIn(user("someone"), AFTER);
        assertThat(gate.reservesOnly(user("someone"), AFTER)).isFalse();
    }

    @Test
    @DisplayName("no launch time set: open (local runs, tests)")
    void notSet() {
        LaunchGate open = new LaunchGate("", "", new AdminAccess(""), mock(UserService.class));
        assertThat(open.isOpen(BEFORE)).isTrue();
        assertThat(open.canEnter(user("someone"), BEFORE)).isTrue();
    }
}
