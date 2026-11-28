package dev.portfolio.resourcebooking.shared.error;

import dev.portfolio.resourcebooking.shared.ratelimit.RateLimitExceededException;
import dev.portfolio.resourcebooking.shared.web.CorrelationIdFilter;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Single place that turns exceptions into RFC 9457 Problem Details responses.
 *
 * <p>Every error body has the same shape: {@code type, title, status, detail, instance}, plus
 * {@code code} (a stable machine-readable error code) and {@code requestId} (the correlation id of
 * the failed request). Unexpected exceptions are logged with their stack trace, but the client only
 * gets a generic message. Internal details are never exposed (OWASP A05).
 *
 * <p>Spring MVC's own exceptions (malformed JSON, unsupported media type, ...) are handled by the
 * {@link ResponseEntityExceptionHandler} base class and enriched in {@link
 * #handleExceptionInternal}.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  @ExceptionHandler(ApplicationException.class)
  ResponseEntity<ProblemDetail> handleApplicationException(ApplicationException ex) {
    HttpStatus status = statusOf(ex.category());
    ProblemDetail problem = problem(status, ex.getMessage(), ex.code());
    return ResponseEntity.status(status).body(problem);
  }

  @ExceptionHandler(RateLimitExceededException.class)
  ResponseEntity<ProblemDetail> handleRateLimit(RateLimitExceededException ex) {
    ProblemDetail problem =
        problem(HttpStatus.TOO_MANY_REQUESTS, ex.getMessage(), "rate-limit-exceeded");
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, String.valueOf(ex.retryAfterSeconds()))
        .body(problem);
  }

  /** Reached through the security entry point: missing, malformed, expired or forged token. */
  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex) {
    ProblemDetail problem =
        problem(
            HttpStatus.UNAUTHORIZED,
            "A valid access token is required to access this resource",
            "unauthenticated");
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
        .body(problem);
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex) {
    ProblemDetail problem =
        problem(HttpStatus.FORBIDDEN, "You are not allowed to perform this operation", "forbidden");
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(problem);
  }

  /**
   * A {@code @Version} check failed: someone else changed the row since it was read. The client
   * should re-read and retry.
   */
  @ExceptionHandler(OptimisticLockingFailureException.class)
  ResponseEntity<ProblemDetail> handleOptimisticLock(OptimisticLockingFailureException ex) {
    ProblemDetail problem =
        problem(
            HttpStatus.CONFLICT,
            "The resource was modified concurrently. Reload it and try again.",
            "concurrent-modification");
    return ResponseEntity.status(HttpStatus.CONFLICT).body(problem);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
    log.error("Unhandled exception", ex);
    ProblemDetail problem =
        problem(
            HttpStatus.INTERNAL_SERVER_ERROR,
            "An unexpected error occurred. Quote the requestId when reporting it.",
            "internal-error");
    return ResponseEntity.internalServerError().body(problem);
  }

  /** Bean Validation failures on request bodies: list every invalid field. */
  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ProblemDetail problem =
        problem(HttpStatus.BAD_REQUEST, "Request validation failed", "validation-failed");
    List<FieldViolation> violations =
        ex.getBindingResult().getFieldErrors().stream()
            .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
            .toList();
    problem.setProperty("errors", violations);
    return ResponseEntity.badRequest().body(problem);
  }

  /** Bean Validation failures on query and path parameters, e.g. {@code ?size=1000}. */
  @Override
  protected ResponseEntity<Object> handleHandlerMethodValidationException(
      HandlerMethodValidationException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    ProblemDetail problem =
        problem(HttpStatus.BAD_REQUEST, "Request validation failed", "validation-failed");
    List<FieldViolation> violations =
        ex.getParameterValidationResults().stream()
            .flatMap(result ->
                result.getResolvableErrors().stream()
                    .map(error ->
                        new FieldViolation(
                            result.getMethodParameter().getParameterName(),
                            error.getDefaultMessage())))
            .toList();
    problem.setProperty("errors", violations);
    return ResponseEntity.badRequest().body(problem);
  }

  /** Adds {@code code} and {@code requestId} to the Problem Details built by Spring itself. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(
      Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    if (body instanceof ProblemDetail problem) {
      if (problem.getProperties() == null || !problem.getProperties().containsKey("code")) {
        problem.setProperty("code", "bad-request");
      }
      problem.setProperty("requestId", MDC.get(CorrelationIdFilter.MDC_KEY));
    }
    return super.handleExceptionInternal(ex, body, headers, status, request);
  }

  private static ProblemDetail problem(HttpStatus status, String detail, String code) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
    problem.setProperty("code", code);
    problem.setProperty("requestId", MDC.get(CorrelationIdFilter.MDC_KEY));
    return problem;
  }

  static HttpStatus statusOf(ErrorCategory category) {
    return switch (category) {
      case VALIDATION -> HttpStatus.BAD_REQUEST;
      case UNAUTHENTICATED -> HttpStatus.UNAUTHORIZED;
      case FORBIDDEN -> HttpStatus.FORBIDDEN;
      case NOT_FOUND -> HttpStatus.NOT_FOUND;
      case CONFLICT -> HttpStatus.CONFLICT;
      case BUSINESS_RULE -> HttpStatus.UNPROCESSABLE_CONTENT;
      case PRECONDITION_FAILED -> HttpStatus.PRECONDITION_FAILED;
      case PRECONDITION_REQUIRED -> HttpStatus.PRECONDITION_REQUIRED;
    };
  }

  record FieldViolation(String field, String message) {}
}
