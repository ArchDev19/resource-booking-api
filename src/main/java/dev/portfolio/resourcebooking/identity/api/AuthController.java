package dev.portfolio.resourcebooking.identity.api;

import dev.portfolio.resourcebooking.identity.api.AuthDtos.LoginRequest;
import dev.portfolio.resourcebooking.identity.api.AuthDtos.RefreshTokenRequest;
import dev.portfolio.resourcebooking.identity.api.AuthDtos.RegisterRequest;
import dev.portfolio.resourcebooking.identity.api.AuthDtos.TokenResponse;
import dev.portfolio.resourcebooking.identity.api.AuthDtos.UserResponse;
import dev.portfolio.resourcebooking.identity.application.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Thin HTTP adapter: validates input, delegates to {@link AuthService} and maps the results to
 * DTOs. It contains no business logic. Token responses are marked {@code no-store} so that no proxy
 * or browser cache keeps credentials (RFC 6749 §5.1).
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Register, log in and manage tokens")
class AuthController {

  private final AuthService authService;

  AuthController(AuthService authService) {
    this.authService = authService;
  }

  @PostMapping("/register")
  @Operation(summary = "Create an account")
  @ApiResponse(responseCode = "201", description = "Account created")
  @ApiResponse(responseCode = "400", description = "Invalid input or weak password")
  @ApiResponse(responseCode = "409", description = "Email already registered")
  ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
    var account = authService.register(request.email(), request.password(), request.displayName());
    return ResponseEntity.created(URI.create("/api/v1/users/me")).body(UserResponse.from(account));
  }

  @PostMapping("/login")
  @Operation(summary = "Exchange credentials for an access and a refresh token")
  @ApiResponse(responseCode = "200", description = "Authenticated")
  @ApiResponse(responseCode = "401", description = "Invalid email or password")
  @ApiResponse(responseCode = "429", description = "Too many attempts")
  ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request) {
    return noStore(TokenResponse.from(authService.login(request.email(), request.password())));
  }

  @PostMapping("/refresh")
  @Operation(
      summary = "Rotate a refresh token",
      description =
          "Consumes the refresh token and returns a new pair. Presenting an already-used token"
              + " revokes the whole session.")
  @ApiResponse(responseCode = "200", description = "New token pair")
  @ApiResponse(responseCode = "401", description = "Invalid, expired, revoked or reused token")
  ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
    return noStore(TokenResponse.from(authService.refresh(request.refreshToken())));
  }

  @PostMapping("/logout")
  @Operation(summary = "Revoke the session the refresh token belongs to")
  @ApiResponse(responseCode = "204", description = "Revoked (also returned for unknown tokens)")
  ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
    authService.logout(request.refreshToken());
    return ResponseEntity.noContent().build();
  }

  private static <T> ResponseEntity<T> noStore(T body) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
  }
}
