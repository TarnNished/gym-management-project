package com.muro_akhaladze.gym_task.config;

import com.muro_akhaladze.gym_task.logging.RestLoggingInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.data.web.config.PageableHandlerMethodArgumentResolverCustomizer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

@Configuration
// Serializes Page<T> as {"content": [...], "page": {"size", "number", "totalElements", "totalPages"}}
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class WebConfig implements WebMvcConfigurer {

    private final RestLoggingInterceptor restLoggingInterceptor;

    // Constructor injection
    public WebConfig(RestLoggingInterceptor restLoggingInterceptor) {
        this.restLoggingInterceptor = restLoggingInterceptor;
    }

    /**
     * @EnableSpringDataWebSupport replaces Spring Boot's pageable resolver, so the
     * spring.data.web.pageable.max-page-size property is applied here explicitly (?size=1000 -> 100).
     */
    @Bean
    public PageableHandlerMethodArgumentResolverCustomizer maxPageSizeCustomizer(
            @Value("${spring.data.web.pageable.max-page-size:100}") int maxPageSize) {
        return resolver -> resolver.setMaxPageSize(maxPageSize);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(restLoggingInterceptor).addPathPatterns("/api/**");
    }
}
