package Feat.FeatureMe.config;

import java.io.IOException;
import java.time.Instant;

import org.springframework.beans.factory.ObjectProvider;
import org.jspecify.annotations.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import Feat.FeatureMe.Service.ModerationGate;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Runs after the login is read. Banned accounts can only ask who they are
 * (/api/user/me answers role BANNED, which makes the web and iOS apps log
 * out). Timed-out accounts can look around (and report or block others) but not post,
 * comment, message, like, follow or buy until the timeout ends.
 */
public class ModerationFilter extends OncePerRequestFilter {

    private final ObjectProvider<ModerationGate> gate;

    public ModerationFilter(ObjectProvider<ModerationGate> gate) {
        this.gate = gate;
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
            @NonNull FilterChain chain) throws ServletException, IOException {
        ModerationGate moderation = gate.getIfAvailable();
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (moderation == null || !AuthUtils.isLoggedIn(auth)) {
            chain.doFilter(request, response);
            return;
        }
        Instant now = Instant.now();
        ModerationGate.Restriction r = moderation.restrictionFor(auth.getName(), now);
        if (r == null || allowed(r, request)) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.getWriter().write(r.banned()
            ? "{\"error\":\"This account has been banned.\",\"code\":\"BANNED\"}"
            : "{\"error\":\"You're timed out until " + r.until() + ". You can still look around.\",\"code\":\"TIMED_OUT\",\"until\":\""
                + r.until() + "\"}");
    }

    static boolean allowed(ModerationGate.Restriction r, HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (path.startsWith("/api/user/auth/")) return true; // logging out
        if (r.banned()) return "GET".equals(method) && "/api/user/me".equals(path);
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return true;
        // Counting plays and downloads isn't posting anything, and they can still report people
        return "POST".equals(method) && (path.startsWith("/api/posts/view/") || path.startsWith("/api/posts/download/")
            || path.equals("/api/reports"))
            || (("POST".equals(method) || "DELETE".equals(method)) && path.startsWith("/api/blocks/"));
    }
}
