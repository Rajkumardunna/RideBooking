package com.ridebokking.config;

import com.ridebokking.security.JwtAuthFilter;
import com.ridebokking.security.RateLimitFilter;
import java.util.Arrays;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Who can call which API. Fine-grained checks (owner of booking, operator staff role,
 * City Admin city scope) are done inside the services as well.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http,
            JwtAuthFilter jwtFilter,
            RateLimitFilter rateLimit,
            AppProperties props,
            @Value("${rb.cors.allowed-origin-patterns:}") String configuredOrigins,
            @Value("${springdoc.api-docs.enabled:false}") boolean swaggerEnabled) throws Exception {
        http.csrf(c -> c.disable()) // stateless API with bearer tokens, no cookies
            .cors(c -> c.configurationSource(corsSource(props.isTesting(), configuredOrigins)))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(h -> h.frameOptions(f -> f.deny()))
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) -> {
                    res.setStatus(401);
                    res.setContentType("application/json");
                    res.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"Please log in\"}");
                })
                .accessDeniedHandler((req, res, ex) -> {
                    res.setStatus(403);
                    res.setContentType("application/json");
                    res.getWriter().write("{\"code\":\"FORBIDDEN\",\"message\":\"You do not have permission for this action\"}");
                }))
            // Swagger UI + OpenAPI JSON: open only where the profile switches springdoc on (never production).
            .authorizeHttpRequests(a -> (swaggerEnabled
                    ? a.requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**").permitAll()
                    : a)
                .requestMatchers("/api/auth/**", "/actuator/health", "/actuator/info").permitAll()
                // DEV OTP lookup: guarded by its own X-RB-Dev-Key check and answers 404 in production.
                .requestMatchers(HttpMethod.GET, "/api/dev/otp", "/api/dev/email-token").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/public/**").permitAll()
                .requestMatchers("/api/public/**").permitAll()
                // Partner API for operators' own websites: checked by PartnerKeyService (X-Api-Key), never by a sign-in.
                .requestMatchers("/api/partner/**").permitAll()
                .requestMatchers("/api/admin/**").hasAnyRole("SUPER_ADMIN", "CITY_ADMIN", "SUPPORT_ADMIN")
                // Any signed-in person may ask for their operator status: OperatorAccess answers "not staff" or
                // "pending"/"rejected" (403) until Admin approves, so the operator portal can guide a new operator.
                .requestMatchers(HttpMethod.GET, "/api/operator/me").authenticated()
                .requestMatchers("/api/operator/**").hasAnyRole("OPERATOR", "SUPER_ADMIN")
                .requestMatchers("/api/driver/**").authenticated() // driver checks are in the services (verification state)
                .requestMatchers("/ws/**").authenticated()
                .anyRequest().authenticated())
            .addFilterBefore(rateLimit, UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** The filters run inside the security chain only; stop Spring from adding them a second time. */
    @Bean
    public FilterRegistrationBean<JwtAuthFilter> jwtFilterRegistration(JwtAuthFilter f) {
        FilterRegistrationBean<JwtAuthFilter> r = new FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }

    @Bean
    public FilterRegistrationBean<RateLimitFilter> rateLimitRegistration(RateLimitFilter f) {
        FilterRegistrationBean<RateLimitFilter> r = new FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }

    /**
     * Browser origins are exact host origins, not URL paths. Hosted DEV/production
     * must provide a comma-separated allow-list through RB_CORS_ALLOWED_ORIGIN_PATTERNS.
     * Local testing retains localhost and private-Wi-Fi access.
     */
    static CorsConfigurationSource corsSource(boolean testing, String configuredOrigins) {
        CorsConfiguration c = new CorsConfiguration();
        List<String> origins = new java.util.ArrayList<>();
        if (testing) {
            origins.addAll(List.of("http://localhost:*", "http://127.0.0.1:*",
                    "http://192.168.*", "http://10.*", "http://172.*"));
        }
        if (configuredOrigins != null && !configuredOrigins.isBlank()) {
            Arrays.stream(configuredOrigins.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .forEach(origins::add);
        }
        c.setAllowedOriginPatterns(origins);
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "Accept-Language"));
        UrlBasedCorsConfigurationSource src = new UrlBasedCorsConfigurationSource();
        src.registerCorsConfiguration("/**", c);
        return src;
    }
}
