package dev.portfolio.resourcebooking.identity.api;

import dev.portfolio.resourcebooking.identity.api.AuthDtos.UserResponse;
import dev.portfolio.resourcebooking.identity.application.UserService;
import dev.portfolio.resourcebooking.shared.openapi.OpenApiConfig;
import dev.portfolio.resourcebooking.shared.security.AuthenticatedUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class UserController {

  private final UserService userService;

  UserController(UserService userService) {
    this.userService = userService;
  }

  /**
   * The id comes from the validated token, never from the URL. There is no {@code /users/{id}}, so
   * a caller cannot ask for someone else's profile (no IDOR surface).
   */
  @GetMapping("/me")
  @Operation(summary = "Profile of the authenticated user")
  UserResponse me(@AuthenticationPrincipal Jwt jwt) {
    return UserResponse.from(userService.getById(AuthenticatedUser.idOf(jwt)));
  }
}
