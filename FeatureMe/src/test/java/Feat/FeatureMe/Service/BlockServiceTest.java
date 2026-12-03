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
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;

import Feat.FeatureMe.Entity.Block;
import Feat.FeatureMe.Entity.User;

@DisplayName("Blocking")
class BlockServiceTest {

    private final MongoTemplate mongo = mock(MongoTemplate.class);
    private final UserRelationService relations = mock(UserRelationService.class);
    private final BlockService service = new BlockService(mongo, relations);
    private final Instant now = Instant.parse("2026-12-02T12:00:00Z");

    @Test
    @DisplayName("blocking stops both follows")
    void unfollowsBothWays() {
        when(mongo.exists(any(Query.class), eq(User.class))).thenReturn(true);
        service.block("me", "troll", now);
        verify(mongo).insert(any(Block.class));
        verify(relations).unfollowIfFollowing("me", "troll");
        verify(relations).unfollowIfFollowing("troll", "me");
    }

    @Test
    @DisplayName("blocking twice is fine; yourself or nobody isn't")
    void edges() {
        when(mongo.exists(any(Query.class), eq(User.class))).thenReturn(true);
        when(mongo.insert(any(Block.class))).thenThrow(new DuplicateKeyException("dup"));
        service.block("me", "troll", now);
        verify(relations, never()).unfollowIfFollowing(any(), any());

        assertThatThrownBy(() -> service.block("me", "me", now)).hasMessageContaining("yourself");
        when(mongo.exists(any(Query.class), eq(User.class))).thenReturn(false);
        assertThatThrownBy(() -> service.block("me", "ghost", now))
            .satisfies(e -> assertThat(((SaleException) e).status()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("a block either way refuses with a message that doesn't say who blocked whom")
    void refuses() {
        when(mongo.exists(any(Query.class), eq(Block.class))).thenReturn(true);
        assertThatThrownBy(() -> service.requireNotBlocked("a", "b"))
            .satisfies(e -> assertThat(((SaleException) e).status()).isEqualTo(HttpStatus.FORBIDDEN))
            .hasMessage(BlockService.REFUSED);
        assertThatThrownBy(() -> service.requireNotBlockedWithAny("a", List.of("b", "c"))).hasMessage(BlockService.REFUSED);
        // Nobody to check: no query at all
        service.requireNotBlockedWithAny("a", List.of());
        assertThat(service.blockedEitherWay("a", "a")).isFalse();
    }
}
