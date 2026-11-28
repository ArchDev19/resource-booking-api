package dev.portfolio.resourcebooking.shared.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Token-bucket rate limiting for the public authentication endpoints (brute force and credential
 * stuffing protection, OWASP API4).
 *
 * <p>One bucket per client IP. Buckets live in a size-bounded Caffeine cache that evicts idle
 * entries, so an attacker rotating IPs cannot exhaust memory. State is in-memory, so with several
 * instances each one enforces its own budget. A shared store (Redis) would fix that; see ADR-0003.
 *
 * <p>The client IP is {@link HttpServletRequest#getRemoteAddr()}. {@code X-Forwarded-For} is not
 * trusted, because any client can forge it. Behind a reverse proxy, enable {@code
 * server.forward-headers-strategy} so the container resolves the real IP from trusted headers.
 *
 * <p>Runs before Spring Security, so rejected requests cost no password hashing. Rejections are
 * delegated to the MVC exception resolver, so they get the same Problem Details body as any other
 * error.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@EnableConfigurationProperties(AuthRateLimitProperties.class)
public class AuthRateLimitFilter extends OncePerRequestFilter {

  private static final String AUTH_PATH_PREFIX = "/api/v1/auth/";
  private static final long MAX_TRACKED_CLIENTS = 100_000;

  private final AuthRateLimitProperties properties;
  private final HandlerExceptionResolver exceptionResolver;
  private final Cache<String, Bucket> buckets;

  public AuthRateLimitFilter(
      AuthRateLimitProperties properties,
      @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
    this.properties = properties;
    this.exceptionResolver = exceptionResolver;
    this.buckets =
        Caffeine.newBuilder()
            .maximumSize(MAX_TRACKED_CLIENTS)
            .expireAfterAccess(properties.refillPeriod().multipliedBy(2))
            .build();
  }

  @Override
  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !HttpMethod.POST.matches(request.getMethod())
        || !request.getRequestURI().startsWith(AUTH_PATH_PREFIX);
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Bucket bucket = buckets.get(request.getRemoteAddr(), ignored -> newBucket());
    ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
    if (probe.isConsumed()) {
      response.setHeader("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
      chain.doFilter(request, response);
      return;
    }
    var exception =
        new RateLimitExceededException(Duration.ofNanos(probe.getNanosToWaitForRefill()));
    exceptionResolver.resolveException(request, response, null, exception);
  }

  private Bucket newBucket() {
    return Bucket.builder()
        .addLimit(limit ->
            limit
                .capacity(properties.capacity())
                .refillGreedy(properties.capacity(), properties.refillPeriod()))
        .build();
  }
}
