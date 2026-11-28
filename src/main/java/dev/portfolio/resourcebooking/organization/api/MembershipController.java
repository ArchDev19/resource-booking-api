package dev.portfolio.resourcebooking.organization.api;

import dev.portfolio.resourcebooking.organization.api.OrganizationDtos.AddMemberRequest;
import dev.portfolio.resourcebooking.organization.api.OrganizationDtos.ChangeRoleRequest;
import dev.portfolio.resourcebooking.organization.api.OrganizationDtos.MemberResponse;
import dev.portfolio.resourcebooking.organization.application.MembershipService;
import dev.portfolio.resourcebooking.shared.openapi.OpenApiConfig;
import dev.portfolio.resourcebooking.shared.security.AuthenticatedUser;
import dev.portfolio.resourcebooking.shared.web.PageResponse;
import dev.portfolio.resourcebooking.shared.web.Paging;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/members")
@Tag(name = "Members", description = "Who belongs to an organization, and with which role")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class MembershipController {

  /** Oldest members first; the id breaks ties so pages never overlap or skip rows. */
  private static final Sort MEMBER_ORDER = Sort.by("createdAt", "id");

  private final MembershipService membershipService;

  MembershipController(MembershipService membershipService) {
    this.membershipService = membershipService;
  }

  @GetMapping
  @Operation(summary = "List members (MANAGER or ADMIN)")
  PageResponse<MemberResponse> list(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) @Min(1) @Max(Paging.MAX_SIZE)
          int size) {
    var result =
        membershipService.list(
            organizationId, AuthenticatedUser.idOf(jwt), PageRequest.of(page, size, MEMBER_ORDER));
    return PageResponse.from(result, MemberResponse::from);
  }

  @PostMapping
  @Operation(summary = "Add a registered user to the organization (ADMIN)")
  @ApiResponse(responseCode = "201", description = "Member added")
  @ApiResponse(responseCode = "404", description = "Organization or user not found")
  @ApiResponse(responseCode = "409", description = "Already a member")
  ResponseEntity<MemberResponse> add(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @Valid @RequestBody AddMemberRequest request) {
    var member =
        membershipService.add(
            organizationId, AuthenticatedUser.idOf(jwt), request.email(), request.role());
    URI location =
        URI.create(
            "/api/v1/organizations/%s/members/%s".formatted(organizationId, member.userId()));
    return ResponseEntity.created(location).body(MemberResponse.from(member));
  }

  @PatchMapping("/{userId}")
  @Operation(summary = "Change a member's role (ADMIN)")
  @ApiResponse(responseCode = "422", description = "Would leave the organization without an admin")
  MemberResponse changeRole(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID userId,
      @Valid @RequestBody ChangeRoleRequest request) {
    return MemberResponse.from(
        membershipService.changeRole(
            organizationId, AuthenticatedUser.idOf(jwt), userId, request.role()));
  }

  @DeleteMapping("/{userId}")
  @Operation(summary = "Remove a member (ADMIN), or leave the organization (yourself)")
  @ApiResponse(responseCode = "204", description = "Removed")
  @ApiResponse(responseCode = "422", description = "Would leave the organization without an admin")
  ResponseEntity<Void> remove(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @PathVariable UUID userId) {
    membershipService.remove(organizationId, AuthenticatedUser.idOf(jwt), userId);
    return ResponseEntity.noContent().build();
  }
}
