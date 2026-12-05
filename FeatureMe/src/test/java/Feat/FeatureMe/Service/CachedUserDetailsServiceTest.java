package Feat.FeatureMe.Service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.UserRepository;

@DisplayName("Logged-in user cache (Redis)")
class CachedUserDetailsServiceTest {

    /** Same serializer as RedisConfig; the fake Redis stores real bytes */
    private final GenericJacksonJsonRedisSerializer json = GenericJacksonJsonRedisSerializer.builder().build();
    private final Map<String, byte[]> redis = new HashMap<>();
    private UserRepository users;
    private CachedUserDetailsService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        users = mock(UserRepository.class);
        RedisTemplate<String, Object> template = mock(RedisTemplate.class);
        ValueOperations<String, Object> values = mock(ValueOperations.class);
        when(template.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenAnswer(call -> {
            byte[] bytes = redis.get((String) call.getArgument(0));
            return bytes == null ? null : json.deserialize(bytes);
        });
        doAnswer(call -> redis.put(call.getArgument(0), json.serialize(call.getArgument(1))))
            .when(values).set(anyString(), any(), any(Duration.class));
        service = new CachedUserDetailsService();
        ReflectionTestUtils.setField(service, "userRepository", users);
        ReflectionTestUtils.setField(service, "redisTemplate", template);

        User jane = new User();
        jane.setUserName("jane");
        jane.setPassword("$2a$hash");
        jane.setRole("USER");
        when(users.findByUserName("jane")).thenReturn(Optional.of(jane));
    }

    @Test
    @DisplayName("the second lookup comes from the cache, with the same name, password hash and role")
    void roundTrip() {
        UserDetails first = service.loadUserByUsername("jane");
        UserDetails second = service.loadUserByUsername("jane");
        verify(users, org.mockito.Mockito.times(1)).findByUserName("jane");
        assertThat(second.getUsername()).isEqualTo("jane");
        assertThat(second.getPassword()).isEqualTo(first.getPassword()).isEqualTo("$2a$hash");
        assertThat(second.getAuthorities()).extracting(Object::toString).containsExactly("USER");
        // No Java class names are stored in Redis
        assertThat(new String(redis.get("user_details:jane"), StandardCharsets.UTF_8)).doesNotContain("@class");
    }

    @Test
    @DisplayName("an entry in the old format is treated as a miss and loaded fresh, not an error")
    void oldFormat() {
        redis.put("user_details:jane", ("{\"@class\":\"org.springframework.security.core.userdetails.User\","
            + "\"username\":\"jane\",\"password\":\"x\",\"authorities\":[\"java.util.Collections$UnmodifiableSet\",[]]}")
            .getBytes(StandardCharsets.UTF_8));
        UserDetails user = service.loadUserByUsername("jane");
        assertThat(user.getPassword()).isEqualTo("$2a$hash");
        verify(users).findByUserName(eq("jane"));
    }

    @Test
    @DisplayName("garbage in Redis is a miss too")
    void garbage() {
        redis.put("user_details:jane", "not json".getBytes(StandardCharsets.UTF_8));
        assertThat(service.loadUserByUsername("jane").getUsername()).isEqualTo("jane");
        verify(users, never()).findByUserName("someone-else");
    }
}
