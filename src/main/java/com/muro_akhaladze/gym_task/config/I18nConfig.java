package com.muro_akhaladze.gym_task.config;

import com.muro_akhaladze.gym_task.i18n.ApiLocaleResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.servlet.LocaleResolver;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Localization (i18n).
 * <ul>
 *   <li>{@link MessageSource}: Spring Boot's, reading messages.properties (Georgian, primary and fallback) and
 *       messages_en.properties (English); see spring.messages.* in application.properties</li>
 *   <li>{@link LocaleResolver}: {@link ApiLocaleResolver} ({@code ?lang=}, then Accept-Language, default ka)</li>
 *   <li>Bean Validation messages ({@code message = "{validation.firstName.required}"}) are resolved from the same
 *       bundles, in the request's language</li>
 * </ul>
 */
@Configuration
public class I18nConfig {

    /** Bean name "localeResolver" is what Spring MVC's DispatcherServlet looks for. */
    @Bean
    public LocaleResolver localeResolver(@Value("${app.i18n.supported-locales:ka,en}") String supported,
                                         @Value("${app.i18n.default-locale:ka}") String defaultLocale) {
        List<Locale> locales = Arrays.stream(supported.split(","))
                .map(String::trim).map(Locale::forLanguageTag).toList();
        return new ApiLocaleResolver(locales, Locale.forLanguageTag(defaultLocale));
    }

    /**
     * Validator whose messages come from messages*.properties. LocalValidatorFactoryBean interpolates them
     * with the locale of the current request (LocaleContextHolder).
     */
    @Bean
    public LocalValidatorFactoryBean validator(MessageSource messageSource) {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.setValidationMessageSource(messageSource);
        return validator;
    }
}
