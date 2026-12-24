package com.muro_akhaladze.gym_task.i18n;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.LocaleResolver;

import java.util.List;
import java.util.Locale;

/**
 * Stateless locale resolution for the REST API, in this order:
 * <ol>
 *   <li>{@code ?lang=en} query parameter (handy in a browser or Swagger UI)</li>
 *   <li>the {@code Accept-Language} header (e.g. {@code en-US,en;q=0.9}), honouring q-values, matched by language
 *       against the supported languages</li>
 *   <li>Georgian ({@code ka}), the primary language, for anything else: no header, an unsupported language,
 *       or a malformed header. The JVM/system locale is never used.</li>
 * </ol>
 * Nothing is stored in a session or cookie: every request says which language it wants.
 */
public class ApiLocaleResolver implements LocaleResolver {

    public static final String LANG_PARAM = "lang";

    private final List<Locale> supportedLocales;
    private final Locale defaultLocale;

    public ApiLocaleResolver(List<Locale> supportedLocales, Locale defaultLocale) {
        this.supportedLocales = List.copyOf(supportedLocales);
        this.defaultLocale = defaultLocale;
    }

    public List<Locale> getSupportedLocales() {
        return supportedLocales;
    }

    public Locale getDefaultLocale() {
        return defaultLocale;
    }

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        Locale fromParam = match(request.getParameter(LANG_PARAM));
        if (fromParam != null) {
            return fromParam;
        }
        Locale fromHeader = match(request.getHeader(HttpHeaders.ACCEPT_LANGUAGE));
        return fromHeader != null ? fromHeader : defaultLocale;
    }

    /** Best supported language for a language tag or an Accept-Language list; null if none or malformed. */
    private Locale match(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            // LanguageRange.parse handles "en-US,en;q=0.9,ka;q=0.8" and sorts by q-value; q=0 ranges are dropped
            for (Locale.LanguageRange range : Locale.LanguageRange.parse(value.trim())) {
                if (range.getWeight() == 0) {
                    continue;
                }
                String language = range.getRange().split("-")[0];
                for (Locale supported : supportedLocales) {
                    if (supported.getLanguage().equalsIgnoreCase(language)) {
                        return supported;
                    }
                }
            }
        } catch (IllegalArgumentException malformed) {
            return null; // e.g. "," or "en;q=abc": fall back to the default language
        }
        return null;
    }

    @Override
    public void setLocale(HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response, Locale locale) {
        throw new UnsupportedOperationException("Stateless API: choose the language per request (?lang= or Accept-Language)");
    }
}
