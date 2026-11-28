package dev.portfolio.resourcebooking.shared.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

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
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
class SecurityConfig {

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

  /**
   * Delegating encoder: hashes new passwords with bcrypt and stores the algorithm id as a prefix
   * ({@code {bcrypt}$2a$...}), so the algorithm can be upgraded later without a mass reset.
   */
  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }
}
