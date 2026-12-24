package com.muro_akhaladze.gym_task.security;

import com.muro_akhaladze.gym_task.entity.User;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Date;

@Service
@Slf4j
public class JwtService {

    /** Issue time in milliseconds (the standard "iat" claim only has seconds). */
    private static final String ISSUED_AT_MILLIS = "iat_ms";

    private final SecretKey key;
    private final long expirationMs;

    public JwtService(@Value("${jwt.secret:}") String secret,
                      @Value("${jwt.expiration-ms:36000000}") long expirationMs) {
        byte[] bytes;
        if (secret == null || secret.isBlank()) {
            bytes = new byte[64];
            new SecureRandom().nextBytes(bytes);
            log.warn("JWT_SECRET is not set - using a random secret; issued tokens become invalid after a restart");
        } else {
            bytes = secret.getBytes(StandardCharsets.UTF_8);
            if (bytes.length < 32) {
                throw new IllegalStateException("JWT_SECRET must be at least 32 characters long");
            }
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.expirationMs = expirationMs;
    }

    public String generateToken(UserDetails userDetails) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .setSubject(userDetails.getUsername())
                .setIssuedAt(new Date(now))
                .claim(ISSUED_AT_MILLIS, now)
                .setExpiration(new Date(now + expirationMs))
                .signWith(key)
                .compact();
    }

    /** Returns the username, or null if the token is invalid/expired. */
    public String extractUsername(String token) {
        try {
            return parse(token).getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        try {
            Claims claims = parse(token);
            return claims.getSubject().equals(userDetails.getUsername())
                    && claims.getExpiration().after(new Date())
                    && userDetails.isEnabled()
                    && !isRevoked(claims, userDetails);
        } catch (JwtException | IllegalArgumentException e) {
            return false;
        }
    }

    /** True if the user logged out or changed the password after this token was issued. */
    private static boolean isRevoked(Claims claims, UserDetails userDetails) {
        if (!(userDetails instanceof User user) || user.getTokensRevokedAt() == null) {
            return false;
        }
        Long issuedAt = claims.get(ISSUED_AT_MILLIS, Long.class);
        return issuedAt == null || issuedAt <= user.getTokensRevokedAt();
    }

    /**
     * Why a token cannot be used, for the security audit log: "expired", "invalid_signature", "malformed"
     * or "invalid"; null if it parses. The token itself is never logged.
     */
    public String rejectionReason(String token) {
        try {
            parse(token);
            return null;
        } catch (io.jsonwebtoken.ExpiredJwtException e) {
            return "expired";
        } catch (io.jsonwebtoken.security.SecurityException e) {
            return "invalid_signature";
        } catch (io.jsonwebtoken.MalformedJwtException e) {
            return "malformed";
        } catch (JwtException | IllegalArgumentException e) {
            return "invalid";
        }
    }

    /** The subject of an expired (but genuinely signed) token, so the audit line can name the user. */
    public String subjectOfExpired(String token) {
        try {
            return parse(token).getSubject();
        } catch (io.jsonwebtoken.ExpiredJwtException e) {
            return e.getClaims().getSubject();
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
    }

    private Claims parse(String token) {
        return Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(token).getBody();
    }
}
