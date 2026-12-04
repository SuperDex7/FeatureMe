package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import Feat.FeatureMe.Entity.User;

@DisplayName("The 'FeatureMe is live' email to people who reserved a name")
class LaunchEmailServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);

    private LaunchEmailService service(Instant launchAt, String key) {
        LaunchGate gate = new LaunchGate(launchAt.toString(), "", new AdminAccess(""), mock(UserService.class));
        return new LaunchEmailService(mongo, gate, key, "https://featureme.co");
    }

    @Test
    @DisplayName("can't be sent before FeatureMe is open")
    void notBeforeLaunch() {
        LaunchEmailService s = service(Instant.now().plusSeconds(3600), "key");
        assertThatThrownBy(() -> s.sendAll(Instant.now())).isInstanceOf(SaleException.class)
            .hasMessageContaining("isn't open yet");
        verify(mongo, never()).findAndModify(any(Query.class), any(), any(), eq(User.class));
    }

    @Test
    @DisplayName("counts who reserved and who's still waiting; nothing to send means nothing starts")
    void status() {
        LaunchEmailService s = service(Instant.now().minusSeconds(60), "key");
        when(mongo.count(any(Query.class), eq(User.class))).thenReturn(0L);
        LaunchEmailService.Status st = s.status(Instant.now());
        assertThat(st.open()).isTrue();
        assertThat(s.sendAll(Instant.now())).isZero();
        verify(mongo, never()).findAndModify(any(Query.class), any(), any(), eq(User.class));
    }

    @Test
    @DisplayName("only people who reserved and haven't had it; names are escaped in the email")
    void query() {
        assertThat(LaunchEmailService.waiting().getQueryObject().toJson())
            .contains("reservedAt").contains("launchEmailSentAt");
        String html = service(Instant.now(), "key").html("<b>x</b>");
        assertThat(html).contains("@&lt;b&gt;x&lt;/b&gt;").contains("https://featureme.co/login");
    }
}
