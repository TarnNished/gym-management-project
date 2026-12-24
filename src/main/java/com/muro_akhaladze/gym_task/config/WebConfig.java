package com.muro_akhaladze.gym_task.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.data.web.config.PageableHandlerMethodArgumentResolverCustomizer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

/**
 * Spring MVC settings. Request logging, the transaction id and Content-Language are handled by
 * {@link com.muro_akhaladze.gym_task.logging.RequestLoggingFilter} (a servlet filter, so it also covers
 * requests rejected before reaching a controller).
 */
@Configuration
// Serializes Page<T> as {"content": [...], "page": {"size", "number", "totalElements", "totalPages"}}
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class WebConfig implements WebMvcConfigurer {

    /**
     * @EnableSpringDataWebSupport replaces Spring Boot's pageable resolver, so the
     * spring.data.web.pageable.max-page-size property is applied here explicitly (?size=1000 -> 100).
     */
    @Bean
    public PageableHandlerMethodArgumentResolverCustomizer maxPageSizeCustomizer(
            @Value("${spring.data.web.pageable.max-page-size:100}") int maxPageSize) {
        return resolver -> resolver.setMaxPageSize(maxPageSize);
    }
}
