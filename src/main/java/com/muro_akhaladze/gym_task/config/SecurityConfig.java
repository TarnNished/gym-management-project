package com.muro_akhaladze.gym_task.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.muro_akhaladze.gym_task.i18n.Messages;
import com.muro_akhaladze.gym_task.logging.SecurityAudit;
import com.muro_akhaladze.gym_task.logging.UserMdcFilter;
import org.springframework.web.servlet.LocaleResolver;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import com.muro_akhaladze.gym_task.security.BasicAuthLockoutFilter;
import com.muro_akhaladze.gym_task.security.CustomUserDetailsService;
import com.muro_akhaladze.gym_task.security.JwtAuthFilter;
import com.muro_akhaladze.gym_task.security.LoginAttemptService;
import com.muro_akhaladze.gym_task.security.SecurityErrorWriter;
import com.muro_akhaladze.gym_task.security.TokenRevokingLogoutHandler;
import com.muro_akhaladze.gym_task.dto.common.MessageResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.web.util.matcher.AntPathRequestMatcher;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

/**
 * Replaces Spring Boot's default security setup (form login + generated password) with a
 * stateless REST setup:
 * <ul>
 *   <li>HTTP Basic or a JWT (from POST /api/v1/auth/login) on every request; no session, no HTML login form</li>
 *   <li>users and BCrypt password hashes come from the database ({@link CustomUserDetailsService})</li>
 *   <li>CSRF disabled (no cookies/sessions, so there is nothing for CSRF to protect)</li>
 *   <li>401/403 answered as JSON in the same shape as every other error</li>
 * </ul>
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /** Endpoints anyone may call. Everything else (incl. every PUT, PATCH, DELETE and all other POSTs) needs a login. */
    private static final String[] PUBLIC_DOCS_AND_PAGES = {
            "/favicon.ico", "/error",
            "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs*", "/v3/api-docs/**", "/actuator/health", "/actuator/health/**"};

    private final CustomUserDetailsService userDetailsService;
    private final JwtAuthFilter jwtAuthFilter;
    private final SecurityErrorWriter errorWriter;
    private final LoginAttemptService loginAttemptService;
    private final TokenRevokingLogoutHandler logoutHandler;
    private final ObjectMapper objectMapper;
    /** H2 console is off by default (H2_CONSOLE_ENABLED=true turns it on for local debugging). */
    private final boolean h2ConsoleEnabled;

    // Constructor injection
    public SecurityConfig(CustomUserDetailsService userDetailsService, JwtAuthFilter jwtAuthFilter,
                          LoginAttemptService loginAttemptService, TokenRevokingLogoutHandler logoutHandler,
                          ObjectMapper objectMapper, Messages messages, LocaleResolver localeResolver,
                          @Value("${spring.h2.console.enabled:false}") boolean h2ConsoleEnabled) {
        this.userDetailsService = userDetailsService;
        this.jwtAuthFilter = jwtAuthFilter;
        this.loginAttemptService = loginAttemptService;
        this.logoutHandler = logoutHandler;
        this.objectMapper = objectMapper;
        this.errorWriter = new SecurityErrorWriter(objectMapper, messages, localeResolver);
        this.h2ConsoleEnabled = h2ConsoleEnabled;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                // Pure REST API without cookies or sessions -> CSRF protection is not needed (csrf.disable()).
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin())) // H2 console uses frames
                .authorizeHttpRequests(auth -> auth
                        // CORS preflight requests carry no credentials
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // Sign-up and login must be public: you cannot be logged in before you have an account.
                        .requestMatchers(HttpMethod.POST, "/api/v1/trainers", "/api/v1/trainees", "/api/v1/auth/login").permitAll()
                        // Read-only reference data is public; changing it is for admins only
                        .requestMatchers(HttpMethod.GET, "/api/v1/training-types", "/api/v1/training-types/*").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/api/v1/training-types", "/api/v1/training-types/*").permitAll()
                        .requestMatchers("/api/v1/training-types", "/api/v1/training-types/*").hasRole("ADMIN")
                        // Swagger UI, OpenAPI JSON, error page, health
                        .requestMatchers(PUBLIC_DOCS_AND_PAGES).permitAll()
                        // other actuator endpoints (metrics, info) are for admins only
                        .requestMatchers("/actuator/**").hasRole("ADMIN")
                        // local debugging only, and only when explicitly enabled
                        .requestMatchers("/h2-console/**").access((authentication, context) ->
                                new AuthorizationDecision(h2ConsoleEnabled))
                        .anyRequest().authenticated())
                // Stateless: no HTTP session, credentials are sent with every request.
                .sessionManagement(sess -> sess.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // HTTP Basic: "Authorization: Basic base64(username:password)", checked against the database.
                // Same as httpBasic(Customizer.withDefaults()), but 401s are JSON instead of a browser login popup.
                .httpBasic(basic -> basic.authenticationEntryPoint((request, response, e) ->
                        unauthorized(request, response)))
                // Logout: POST /api/v1/auth/logout. There is no server session to destroy (stateless), so logout
                // revokes every JWT issued to the caller (TokenRevokingLogoutHandler) and answers 200 JSON;
                // without valid credentials it answers 401. Basic credentials are simply no longer sent by the client.
                .logout(logout -> logout
                        .logoutRequestMatcher(new AntPathRequestMatcher("/api/v1/auth/logout", "POST"))
                        .addLogoutHandler(logoutHandler)
                        .logoutSuccessHandler((request, response, auth) -> {
                            Object user = request.getAttribute(TokenRevokingLogoutHandler.LOGGED_OUT_USER);
                            if (user == null) {
                                unauthorized(request, response);
                                return;
                            }
                            response.setStatus(HttpServletResponse.SC_OK);
                            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            response.setCharacterEncoding("UTF-8");
                            objectMapper.writeValue(response.getOutputStream(),
                                    new MessageResponse(errorWriter.text(request, "status.logout.success", user)));
                        }))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, e) -> unauthorized(request, response))
                        .accessDeniedHandler((request, response, e) -> {
                            SecurityAudit.warn("ACCESS_DENIED", "user={} ip={} {} {}",
                                    request.getUserPrincipal() == null ? "-" : request.getUserPrincipal().getName(),
                                    request.getRemoteAddr(), request.getMethod(), request.getRequestURI());
                            errorWriter.write(request, response, HttpServletResponse.SC_FORBIDDEN, "FORBIDDEN", "error.forbidden");
                        }))
                .authenticationProvider(daoAuthenticationProvider())
                .addFilterBefore(new BasicAuthLockoutFilter(loginAttemptService, errorWriter), BasicAuthenticationFilter.class)
                .addFilterAfter(new UserMdcFilter(), BasicAuthenticationFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /** 401 as JSON. No WWW-Authenticate header, so browsers (and Swagger UI) don't pop up a native login dialog. */
    private void unauthorized(jakarta.servlet.http.HttpServletRequest request, HttpServletResponse response)
            throws java.io.IOException {
        String auth = request.getHeader("Authorization");
        if (auth == null || !auth.regionMatches(true, 0, "Basic ", 0, 6)) {
            // failed Basic logins are already audited as LOGIN_FAILURE by BasicAuthLockoutFilter
            SecurityAudit.info("UNAUTHENTICATED", "ip={} {} {}", request.getRemoteAddr(), request.getMethod(), request.getRequestURI());
        }
        errorWriter.write(request, response, HttpServletResponse.SC_UNAUTHORIZED, "UNAUTHORIZED", "error.unauthorized");
    }

    /** Requests the Spring Security firewall refuses (e.g. encoded line breaks or ".." in the path): audited, then 400. */
    @Bean
    public org.springframework.security.web.firewall.RequestRejectedHandler requestRejectedHandler() {
        return (request, response, ex) -> {
            SecurityAudit.warn("REQUEST_REJECTED", "ip={} method={} reason={}", request.getRemoteAddr(), request.getMethod(),
                    ex.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        };
    }

    /** JwtAuthFilter is a @Component; it must only run inside the security chain, not a second time as a servlet filter. */
    @Bean
    public FilterRegistrationBean<JwtAuthFilter> jwtAuthFilterRegistration(JwtAuthFilter filter) {
        FilterRegistrationBean<JwtAuthFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /** BCrypt hashing for every stored password. */
    @Bean
    public static PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Used by POST /api/v1/auth/login; built by Spring from the UserDetailsService and PasswordEncoder beans. */
    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    /** Checks username/password against the users table (UserDetailsService) using BCrypt. */
    private DaoAuthenticationProvider daoAuthenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of("http://localhost:3000"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
