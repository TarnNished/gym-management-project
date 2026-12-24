package com.muro_akhaladze.gym_task.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.LocaleResolver;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The outermost filter (runs before Spring Security), so it sees every request, including ones rejected
 * with 401/403/405/429:
 * <ul>
 *   <li>transaction id: from the X-Transaction-Id header (if it looks safe) or a new UUID; put in the MDC so
 *       every log line of the request carries it, and echoed in the response header</li>
 *   <li>Content-Language: the language this response is in (ka, en, de), resolved by the LocaleResolver</li>
 *   <li>access log: one line per /api request with method, path, status, duration (no query string, headers or body)</li>
 * </ul>
 * The username is added to the MDC by {@link UserMdcFilter} once Spring Security has authenticated the request.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class RequestLoggingFilter extends OncePerRequestFilter {

    public static final String TRANSACTION_ID_HEADER = "X-Transaction-Id";
    public static final String TRANSACTION_ID_KEY = "transactionId";
    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");
    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    private final LocaleResolver localeResolver;

    // Constructor injection
    public RequestLoggingFilter(LocaleResolver localeResolver) {
        this.localeResolver = localeResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String transactionId = request.getHeader(TRANSACTION_ID_HEADER);
        if (transactionId == null || !SAFE_ID.matcher(transactionId).matches()) {
            transactionId = UUID.randomUUID().toString(); // never trust odd client values in logs
        }
        MDC.put(TRANSACTION_ID_KEY, transactionId);
        response.setHeader(TRANSACTION_ID_HEADER, transactionId);
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, localeResolver.resolveLocale(request).toLanguageTag());

        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            String uri = request.getRequestURI();
            if (uri.startsWith("/api/")) {
                long ms = (System.nanoTime() - start) / 1_000_000;
                int status = response.getStatus();
                String outcome = status >= 500 ? "failed" : status >= 400 ? "rejected" : "completed";
                // INFO: the reason of a rejection/failure is logged separately at the right level
                log.info("Request {}: {} {} -> {} ({} ms)", outcome, request.getMethod(), uri, status, ms);
            }
            MDC.remove(UserMdcFilter.USER_KEY);
            MDC.remove(TRANSACTION_ID_KEY);
        }
    }
}
