package dev.portfolio.resourcebooking.shared.security;

import dev.portfolio.resourcebooking.shared.web.CorrelationIdFilter;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Stateless bearer-token API.
 *
 * <ul>
 *   <li><b>Deny by default:</b> only the routes listed below are public; everything else requires a
 *       valid access token.
 *   <li><b>CSRF disabled on purpose:</b> CSRF abuses credentials the browser sends automatically
 *       (cookies). This API takes credentials only from the {@code Authorization} header, which a
 *       cross-site page cannot set. If refresh tokens ever move to cookies, CSRF protection must
 *       come back (ADR-0003).
 *   <li><b>No sessions, form login or HTTP Basic:</b> nothing stateful to hijack.
 *   <li><b>Security headers</b> on every response (OWASP Secure Headers): {@code nosniff}, {@code
 *       DENY} framing, no referrer, {@code no-store} caching and HSTS over HTTPS. A strict {@code
 *       Content-Security-Policy} applies to everything except the Swagger UI, which needs its own
 *       scripts and styles.
 *   <li><b>CORS</b> only for the exact origins in {@code app.cors.allowed-origins}.
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CorsProperties.class)
class SecurityConfig {

  /** An API returns data, never pages: nothing may load, run or frame. */
  static final String API_CONTENT_SECURITY_POLICY = "default-src 'none'; frame-ancestors 'none'";

  private static final String[] PUBLIC_AUTH_ENDPOINTS = {
    "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout"
  };

  private static final String[] PUBLIC_DOCS_AND_PROBES = {
    "/actuator/health/**", "/actuator/info", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html"
  };

  @Bean
  SecurityFilterChain apiSecurityFilterChain(
      HttpSecurity http, ProblemDetailsSecurityHandler problemHandler) throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .cors(Customizer.withDefaults())
        .headers(headers ->
            headers
                .frameOptions(frame -> frame.deny())
                .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                .httpStrictTransportSecurity(
                    hsts -> hsts.includeSubDomains(true).maxAgeInSeconds(31_536_000))
                .addHeaderWriter(
                    new DelegatingRequestMatcherHeaderWriter(
                        new NegatedRequestMatcher(swaggerUi()),
                        new StaticHeadersWriter(
                            "Content-Security-Policy", API_CONTENT_SECURITY_POLICY)))
                .addHeaderWriter(
                    new StaticHeadersWriter(
                        "Permissions-Policy", "camera=(), microphone=(), geolocation=()")))
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth ->
            auth.requestMatchers(HttpMethod.POST, PUBLIC_AUTH_ENDPOINTS)
                .permitAll()
                .requestMatchers(HttpMethod.GET, PUBLIC_DOCS_AND_PROBES)
                .permitAll()
                .requestMatchers("/error")
                .permitAll()
                .anyRequest()
                .authenticated())
        .oauth2ResourceServer(oauth2 ->
            oauth2
                .jwt(Customizer.withDefaults())
                .authenticationEntryPoint(problemHandler)
                .accessDeniedHandler(problemHandler))
        .exceptionHandling(
            ex -> ex.authenticationEntryPoint(problemHandler).accessDeniedHandler(problemHandler));
    return http.build();
  }

  private static RequestMatcher swaggerUi() {
    PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
    return new OrRequestMatcher(paths.matcher("/swagger-ui/**"), paths.matcher("/swagger-ui.html"));
  }

  /**
   * Stateless bearer API: no cookies, so {@code allowCredentials} stays false. Exposed headers are
   * the ones clients need to read: {@code ETag} for conditional updates, {@code Location} after
   * creation, {@code Retry-After} on 429 and {@code X-Request-Id} for support.
   */
  @Bean
  CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    if (properties.allowedOrigins().isEmpty()) {
      return source;
    }
    CorsConfiguration config = new CorsConfiguration();
    config.setAllowedOrigins(properties.allowedOrigins());
    config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
    config.setAllowedHeaders(
        List.of(
            HttpHeaders.AUTHORIZATION,
            HttpHeaders.CONTENT_TYPE,
            HttpHeaders.IF_MATCH,
            HttpHeaders.IF_NONE_MATCH,
            CorrelationIdFilter.HEADER));
    config.setExposedHeaders(
        List.of(
            HttpHeaders.ETAG,
            HttpHeaders.LOCATION,
            HttpHeaders.RETRY_AFTER,
            CorrelationIdFilter.HEADER));
    config.setAllowCredentials(false);
    config.setMaxAge(Duration.ofHours(1));
    source.registerCorsConfiguration("/api/**", config);
    return source;
  }

  /**
   * Delegating encoder: hashes new passwords with bcrypt and stores the algorithm id as a prefix
   * ({@code {bcrypt}$2a$...}), so the algorithm can be upgraded later without a mass reset.
   */
  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }
}
