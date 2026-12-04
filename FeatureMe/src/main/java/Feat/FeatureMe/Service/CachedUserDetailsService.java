package Feat.FeatureMe.Service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import Feat.FeatureMe.Entity.User;
import Feat.FeatureMe.Repository.UserRepository;

import java.time.Duration;
import java.util.Map;

@Service
public class CachedUserDetailsService implements UserDetailsService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RedisTemplate<String, Object> redisTemplate;

    private static final String USER_CACHE_PREFIX = "user_details:";
    private static final Duration CACHE_EXPIRY = Duration.ofMinutes(15);

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        // Try to get from cache first
        String cacheKey = USER_CACHE_PREFIX + username;
        UserDetails cachedUserDetails = fromCache(cacheKey);
        if (cachedUserDetails != null) {
            return cachedUserDetails;
        }

        // If not in cache, fetch from database
        User user = userRepository.findByUserName(username)
            .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

        // Create UserDetails object
        UserDetails userDetails = org.springframework.security.core.userdetails.User.builder()
            .username(user.getUserName())
            .password(user.getPassword())
            .authorities(user.getRole())
            .build();

        // Cache the user details
        if (user.getUserName() != null && user.getPassword() != null && user.getRole() != null) {
            try {
                redisTemplate.opsForValue().set(cacheKey,
                    Map.of("userName", user.getUserName(), "passwordHash", user.getPassword(), "role", user.getRole()), CACHE_EXPIRY);
            } catch (RuntimeException e) {
                // Redis down: just don't cache
            }
        }

        return userDetails;
    }

    /**
     * The cached user, or null on a miss. Anything unreadable (Redis down, or an
     * entry in an older format) counts as a miss and is loaded fresh.
     */
    private UserDetails fromCache(String cacheKey) {
        try {
            if (redisTemplate.opsForValue().get(cacheKey) instanceof Map<?, ?> m
                    && m.get("userName") instanceof String name
                    && m.get("passwordHash") instanceof String hash
                    && m.get("role") instanceof String role) {
                return org.springframework.security.core.userdetails.User.builder()
                    .username(name).password(hash).authorities(role).build();
            }
        } catch (RuntimeException e) {
            // Treated as a miss
        }
        return null;
    }

    /**
     * Invalidate user cache when user data changes
     */
    public void invalidateUserCache(String username) {
        String cacheKey = USER_CACHE_PREFIX + username;
        redisTemplate.delete(cacheKey);
    }

    /**
     * Invalidate all user caches (for admin purposes)
     */
    public void invalidateAllUserCaches() {
        redisTemplate.delete(redisTemplate.keys(USER_CACHE_PREFIX + "*"));
    }

    /**
     * Preload user details into cache
     */
    public void preloadUserDetails(String username) {
        try {
            loadUserByUsername(username);
        } catch (UsernameNotFoundException e) {
            // User doesn't exist, don't cache
        }
    }
}
