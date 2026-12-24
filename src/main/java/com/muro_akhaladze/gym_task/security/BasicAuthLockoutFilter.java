package com.muro_akhaladze.gym_task.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import com.muro_akhaladze.gym_task.logging.SecurityAudit;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Brute-force protection for HTTP Basic, the same rule as POST /api/v1/auth/login:
 * after 3 wrong passwords for a username from one IP, that IP gets 429 for that username for 5 minutes.
 * Runs just before Spring's BasicAuthenticationFilter.
 */
public class BasicAuthLockoutFilter extends OncePerRequestFilter {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(BasicAuthLockoutFilter.class);

    private final LoginAttemptService loginAttemptService;
    private final SecurityErrorWriter errorWriter;

    public BasicAuthLockoutFilter(LoginAttemptService loginAttemptService, SecurityErrorWriter errorWriter) {
        this.loginAttemptService = loginAttemptService;
        this.errorWriter = errorWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String username = basicUsername(request.getHeader(HttpHeaders.AUTHORIZATION));
        if (username == null) {
            chain.doFilter(request, response);
            return;
        }

        String clientIp = request.getRemoteAddr();
        if (loginAttemptService.isBlocked(username, clientIp)) {
            SecurityAudit.warn("LOGIN_BLOCKED", "user={} ip={} method=BASIC path={}", username, clientIp, request.getRequestURI());
            errorWriter.write(request, response, HttpStatus.TOO_MANY_REQUESTS.value(), "TOO_MANY_ATTEMPTS",
                    "error.auth.tooManyAttempts");
            return;
        }

        chain.doFilter(request, response);

        // The security context is still set here (it is cleared further out in the chain).
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && username.equals(auth.getName())) {
            loginAttemptService.loginSucceeded(username, clientIp);
        } else if (response.getStatus() == HttpStatus.UNAUTHORIZED.value()) {
            boolean locked = loginAttemptService.loginFailed(username, clientIp);
            SecurityAudit.warn("LOGIN_FAILURE", "user={} ip={} method=BASIC path={}", username, clientIp, request.getRequestURI());
            if (locked) {
                SecurityAudit.warn("ACCOUNT_LOCKED", "user={} ip={} minutes=5 failedAttempts={}", username, clientIp, LoginAttemptService.MAX_ATTEMPTS);
            }
        }
    }

    /** The username from an "Authorization: Basic base64(username:password)" header, or null. */
    private static String basicUsername(String header) {
        if (header == null || !header.regionMatches(true, 0, "Basic ", 0, 6)) {
            return null;
        }
        try {
            String decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
            int colon = decoded.indexOf(':');
            return colon > 0 ? decoded.substring(0, colon) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
