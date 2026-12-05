package Feat.FeatureMe.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        
        // Use String serializer for keys
        template.setKeySerializer(new StringRedisSerializer());
        template.setHashKeySerializer(new StringRedisSerializer());
        
        // Values are plain JSON (maps, strings, numbers), with no Java class names stored,
        // so nothing in Redis can make the server build an arbitrary class when read
        GenericJacksonJsonRedisSerializer json = GenericJacksonJsonRedisSerializer.builder().build();
        template.setValueSerializer(json);
        template.setHashValueSerializer(json);
        
        template.afterPropertiesSet();
        return template;
    }
}
