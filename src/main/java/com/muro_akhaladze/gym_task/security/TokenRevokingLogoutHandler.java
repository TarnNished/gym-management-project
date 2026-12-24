package com.muro_akhaladze.gym_task.security;

import com.muro_akhaladze.gym_task.logging.SecurityAudit;
import com.muro_akhaladze.gym_task.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Logout for a stateless API. Spring's LogoutFilter runs before authentication, so this handler checks
 * the request's own credentials (JWT or HTTP Basic). If they are valid, every JWT issued to that user
 * so far is revoked. The caller's username is stored in a request attribute so the success handler can
 * answer 200, or 401 when no valid credentials were sent.
 */
@Component
public class TokenRevokingLogoutHandler implements LogoutHandler {

    public static final String LOGGED_OUT_USER = TokenRevokingLogoutHandler.class.getName() + ".user";

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;
    private final UserService userService;
    private final DaoAuthenticationProvider basicChecker;

    // Constructor injection
    public TokenRevokingLogoutHandler(JwtService jwtService, CustomUserDetailsService userDetailsService,
                                      UserService userService, PasswordEncoder passwordEncoder) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
        this.userService = userService;
        this.basicChecker = new DaoAuthenticationProvider();
        this.basicChecker.setUserDetailsService(userDetailsService);
        this.basicChecker.setPasswordEncoder(passwordEncoder);
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication ignored) {
        String username = authenticatedUsername(request.getHeader(HttpHeaders.AUTHORIZATION));
        if (username != null) {
            userService.revokeTokens(username);
            request.setAttribute(LOGGED_OUT_USER, username);
            SecurityAudit.info("LOGOUT", "user={} ip={}", username, request.getRemoteAddr());
        } else {
            SecurityAudit.warn("LOGOUT_REJECTED", "ip={} reason=no valid credentials", request.getRemoteAddr());
        }
    }

    private String authenticatedUsername(String header) {
        if (header == null) {
            return null;
        }
        try {
            if (header.startsWith("Bearer ")) {
                String token = header.substring(7);
                String username = jwtService.extractUsername(token);
                if (username == null) {
                    return null;
                }
                UserDetails user = userDetailsService.loadUserByUsername(username);
                return jwtService.isTokenValid(token, user) ? username : null;
            }
            if (header.regionMatches(true, 0, "Basic ", 0, 6)) {
                String decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
                int colon = decoded.indexOf(':');
                if (colon <= 0) {
                    return null;
                }
                return basicChecker.authenticate(new UsernamePasswordAuthenticationToken(
                        decoded.substring(0, colon), decoded.substring(colon + 1))).getName();
            }
        } catch (UsernameNotFoundException | IllegalArgumentException e) {
            return null;
        } catch (AuthenticationException e) {
            return null;
        }
        return null;
    }
}
