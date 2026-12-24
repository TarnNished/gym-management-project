package com.muro_akhaladze.gym_task.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Runs inside the security chain right after authentication (JWT or HTTP Basic) and puts the username
 * into the MDC, so every later log line of the request, including access-denied audit lines, shows who it was.
 * {@link RequestLoggingFilter} removes it when the request ends.
 */
public class UserMdcFilter extends OncePerRequestFilter {

    public static final String USER_KEY = "user";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)) {
            MDC.put(USER_KEY, SecurityAudit.safe(auth.getName()));
        }
        chain.doFilter(request, response);
    }
}
