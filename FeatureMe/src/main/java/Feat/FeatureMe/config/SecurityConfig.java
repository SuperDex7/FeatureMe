package Feat.FeatureMe.config;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import Feat.FeatureMe.Service.JwtService;
import Feat.FeatureMe.Service.CachedUserDetailsService;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig /*extends WebSecurityConfigurationAdapter*/ {
     
    private final JwtService jwtService;
    private final RateLimitingFilter rateLimitingFilter;

    public SecurityConfig(JwtService jwtService, RateLimitingFilter rateLimitingFilter) {
        this.jwtService = jwtService;
        this.rateLimitingFilter = rateLimitingFilter;
    }

    private org.springframework.beans.factory.ObjectProvider<Feat.FeatureMe.Service.SessionGate> sessionGate;

    @org.springframework.beans.factory.annotation.Autowired
    void setSessionGate(org.springframework.beans.factory.ObjectProvider<Feat.FeatureMe.Service.SessionGate> sessionGate) {
        this.sessionGate = sessionGate;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity httpSecurity, CachedUserDetailsService cachedUserDetailsService,
            org.springframework.beans.factory.ObjectProvider<Feat.FeatureMe.Service.ModerationGate> moderationGate,
            org.springframework.beans.factory.ObjectProvider<Feat.FeatureMe.Service.LaunchGate> launchGate) throws Exception{
        return httpSecurity
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(registry ->{
                // Spring's error dispatch must stay reachable, otherwise every error becomes a 401
                registry.requestMatchers("/error").permitAll();
                registry.requestMatchers("/actuator/health").permitAll();

                // Signup, login, password reset, availability checks
                registry.requestMatchers("/api/user/auth/**").permitAll();
                // Whether FeatureMe has launched yet (the countdown)
                registry.requestMatchers(HttpMethod.GET, "/api/launch").permitAll();

                // Payment provider callbacks (no user session; Stripe verifies its signature)
                registry.requestMatchers(HttpMethod.POST, "/api/payment/webhook").permitAll();
                registry.requestMatchers(HttpMethod.POST, "/api/payment/apple-webhook").permitAll();
                // "Report a bug" works logged out too (BugReportService limits it)
                registry.requestMatchers(HttpMethod.POST, "/api/bug-reports").permitAll();

                // Public post pages (shared /post/:id links work while logged out)
                registry.requestMatchers(HttpMethod.GET, "/api/posts/get/**").permitAll();
                registry.requestMatchers(HttpMethod.GET, "/api/posts/views/**").permitAll();
                registry.requestMatchers(HttpMethod.POST, "/api/posts/view/**").permitAll();
                registry.requestMatchers(HttpMethod.GET, "/api/posts/downloads/**").permitAll();
                registry.requestMatchers(HttpMethod.POST, "/api/posts/download/**").permitAll();
                registry.requestMatchers(HttpMethod.GET, "/api/posts/comments/**").permitAll();
                registry.requestMatchers(HttpMethod.GET, "/api/posts/likes/**").permitAll();
                registry.requestMatchers(HttpMethod.GET, "/api/purchases/quote/**").permitAll();
                registry.requestMatchers(HttpMethod.GET, "/api/purchases/apple/quote/**").permitAll();

                // SockJS/STOMP handshake
                registry.requestMatchers("/ws/**").permitAll();

                // Everything else (posts writes, chats, demos, s3, payments, users, relations) needs a valid JWT
                registry.anyRequest().authenticated();
            })
            .addFilterBefore(rateLimitingFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(optimizedJwtAuthenticationFilter(cachedUserDetailsService), UsernamePasswordAuthenticationFilter.class)
            // Banned and timed-out accounts (a plain object, so it only runs in this chain)
            .addFilterAfter(new ModerationFilter(moderationGate), OptimizedJwtAuthenticationFilter.class)
            // Before launch only admins and early-access accounts get in (LaunchGate)
            .addFilterAfter(new LaunchFilter(launchGate), ModerationFilter.class)
            .exceptionHandling(exception -> exception
            .authenticationEntryPoint((request, response, authException) -> {
                // Not logged in. "code" tells clients whether a session just ended
                // (TOKEN_EXPIRED / TOKEN_INVALID) or there never was one (NOT_LOGGED_IN)
                Object reason = request.getAttribute(OptimizedJwtAuthenticationFilter.AUTH_ERROR);
                String code = reason != null ? reason.toString() : "NOT_LOGGED_IN";
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"error\":\"Authentication required\",\"code\":\"" + code + "\"}");
            })
        )
        .build();
    }

    /**
     * Origins allowed for REST CORS and the WebSocket handshake.
     * Production sets ALLOWED_ORIGINS (comma-separated); otherwise local dev origins.
     */
    static List<String> allowedOrigins() {
        String allowedOrigins = System.getenv("ALLOWED_ORIGINS");
        if (allowedOrigins != null && !allowedOrigins.isEmpty()) {
            return Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList();
        }
        return List.of(
            "http://localhost:3000",  // React frontend (HTTP setup)
            "http://localhost:5173",  // Vite dev server
            "https://localhost",      // HTTPS setup with nginx
            "http://localhost",       // HTTP setup with nginx
            "http://10.0.2.2:8080",  // Android emulator backend
            "http://10.0.0.200:8080", // Your computer's IP for backend
            "http://10.0.2.2:3000",  // Android emulator React dev
            "exp://10.0.0.200:8081", // Expo development server
            "exp://localhost:8081"    // Expo local development
        );
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins());

        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("*"));
        configuration.setAllowCredentials(true);
        configuration.setMaxAge(3600L);
        
        // Note: React Native apps don't send cookies by default, so JWT tokens
        // should be sent in Authorization headers instead of cookies for mobile
        
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public OptimizedJwtAuthenticationFilter optimizedJwtAuthenticationFilter(CachedUserDetailsService cachedUserDetailsService) {
        OptimizedJwtAuthenticationFilter filter = new OptimizedJwtAuthenticationFilter(jwtService, cachedUserDetailsService);
        if (sessionGate != null) filter.setSessionGate(sessionGate.getIfAvailable());
        return filter;
    }

    /** Spring Boot would also run every Filter bean on its own, outside the security chain */
    @Bean
    public FilterRegistrationBean<OptimizedJwtAuthenticationFilter> jwtFilterOnlyInSecurityChain(OptimizedJwtAuthenticationFilter filter) {
        FilterRegistrationBean<OptimizedJwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
