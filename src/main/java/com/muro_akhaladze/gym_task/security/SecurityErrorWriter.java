package com.muro_akhaladze.gym_task.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.muro_akhaladze.gym_task.dto.error.ErrorResponse;
import com.muro_akhaladze.gym_task.i18n.Messages;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.LocaleResolver;

import java.io.IOException;
import java.util.Locale;

/**
 * Writes errors from the security filter chain (which runs before Spring MVC) as {@link ErrorResponse} JSON,
 * localized like every other error: the language is resolved with the same {@link LocaleResolver}.
 */
public class SecurityErrorWriter {
    private final ObjectMapper objectMapper;
    private final Messages messages;
    private final LocaleResolver localeResolver;

    public SecurityErrorWriter(ObjectMapper objectMapper, Messages messages, LocaleResolver localeResolver) {
        this.objectMapper = objectMapper;
        this.messages = messages;
        this.localeResolver = localeResolver;
    }

    public void write(HttpServletRequest request, HttpServletResponse response,
                      int status, String code, String messageKey, Object... args) throws IOException {
        Locale locale = localeResolver.resolveLocale(request);
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.setHeader(HttpHeaders.CONTENT_LANGUAGE, locale.toLanguageTag());
        objectMapper.writeValue(response.getOutputStream(),
                new ErrorResponse(status, code, messages.get(locale, messageKey, args), request.getRequestURI(), null));
    }

    /** A localized success text for filter-level responses (logout). */
    public String text(HttpServletRequest request, String messageKey, Object... args) {
        return messages.get(localeResolver.resolveLocale(request), messageKey, args);
    }
}
