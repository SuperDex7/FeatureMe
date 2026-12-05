package Feat.FeatureMe.config;

import java.io.IOException;
import java.time.Instant;

import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import Feat.FeatureMe.Service.LaunchGate;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Before launch, the API only answers admins and early-access accounts (see LaunchGate).
 * Everyone else, logged in or not, gets 403 with code NOT_LAUNCHED, which makes the
 * website and app show the countdown. Logging in, webhooks and the launch time itself
 * stay reachable. After launch this does nothing.
 */
public class LaunchFilter extends OncePerRequestFilter {

    private final ObjectProvider<LaunchGate> gate;

    public LaunchFilter(ObjectProvider<LaunchGate> gate) {
        this.gate = gate;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
            @NonNull FilterChain chain) throws ServletException, IOException {
        LaunchGate launch = gate.getIfAvailable();
        Instant now = Instant.now();
        if (launch == null || launch.isOpen(now) || alwaysOpen(request)) {
            chain.doFilter(request, response);
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (AuthUtils.isLoggedIn(auth) && launch.canEnter(auth.getName(), now)) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + launch.message().replace("\"", "'") + "\",\"code\":\"NOT_LAUNCHED\",\"launchAt\":\""
            + launch.launchAt() + "\"}");
    }

    static boolean alwaysOpen(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/")) return true; // the WebSocket handshake checks its own login
        if ("OPTIONS".equals(request.getMethod())) return true;
        return path.equals("/api/launch")
            // Logging in (only admins and early access get through; see the login endpoints), out, and password resets
            || path.startsWith("/api/user/auth/")
            // Stripe and Apple must always reach us
            || path.contains("webhook");
    }
}
