package com.muro_akhaladze.gym_task.i18n;

import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * Looks up texts in messages*.properties for the current request's language.
 * Inside controllers and exception handlers the language is already resolved by {@link ApiLocaleResolver}
 * (via {@link LocaleContextHolder}); code running in servlet filters passes the locale explicitly.
 */
@Component
public class Messages {

    private final MessageSource messageSource;

    // Constructor injection
    public Messages(MessageSource messageSource) {
        this.messageSource = messageSource;
    }

    /** Text for the current request's language. */
    public String get(String key, Object... args) {
        return get(LocaleContextHolder.getLocale(), key, args);
    }

    /** Text for an explicit language. A missing key falls back to the key itself, never an exception. */
    public String get(Locale locale, String key, Object... args) {
        return messageSource.getMessage(key, plain(args), key, locale);
    }

    /** Numbers as plain strings, so ids are not formatted as "99,999" / "99 999". */
    private static Object[] plain(Object[] args) {
        if (args == null) {
            return new Object[0];
        }
        Object[] out = args.clone();
        for (int i = 0; i < out.length; i++) {
            if (out[i] instanceof Number) {
                out[i] = out[i].toString();
            }
        }
        return out;
    }
}
