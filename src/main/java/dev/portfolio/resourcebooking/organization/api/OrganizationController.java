package dev.portfolio.resourcebooking.organization.api;

import dev.portfolio.resourcebooking.organization.api.OrganizationDtos.BookingPolicyDto;
import dev.portfolio.resourcebooking.organization.api.OrganizationDtos.CreateOrganizationRequest;
import dev.portfolio.resourcebooking.organization.api.OrganizationDtos.OrganizationResponse;
import dev.portfolio.resourcebooking.organization.api.OrganizationDtos.OrganizationSummaryResponse;
import dev.portfolio.resourcebooking.organization.application.OrganizationService;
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
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations")
@Tag(name = "Organizations", description = "Tenants and their booking policy")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class OrganizationController {

  private final OrganizationService organizationService;

  OrganizationController(OrganizationService organizationService) {
    this.organizationService = organizationService;
  }

  @PostMapping
  @Operation(summary = "Create an organization; the caller becomes its first ADMIN")
  @ApiResponse(responseCode = "201", description = "Created")
  @ApiResponse(responseCode = "409", description = "Slug already taken")
  ResponseEntity<OrganizationResponse> create(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateOrganizationRequest request) {
    var organization =
        organizationService.create(AuthenticatedUser.idOf(jwt), request.name(), request.slug());
    return ResponseEntity.created(URI.create("/api/v1/organizations/" + organization.getId()))
        .body(OrganizationResponse.from(organization));
  }

  @GetMapping
  @Operation(summary = "Organizations the caller belongs to, with the caller's role")
  PageResponse<OrganizationSummaryResponse> listMine(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) @Min(1) @Max(Paging.MAX_SIZE)
          int size) {
    var result =
        organizationService.listForUser(AuthenticatedUser.idOf(jwt), PageRequest.of(page, size));
    return PageResponse.from(result, OrganizationSummaryResponse::from);
  }

  @GetMapping("/{organizationId}")
  @Operation(summary = "Organization details (any member)")
  @ApiResponse(responseCode = "404", description = "Not found, or the caller is not a member")
  OrganizationResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID organizationId) {
    return OrganizationResponse.from(
        organizationService.get(organizationId, AuthenticatedUser.idOf(jwt)));
  }

  @PutMapping("/{organizationId}/booking-policy")
  @Operation(summary = "Replace the booking policy (ADMIN)")
  @ApiResponse(responseCode = "403", description = "Caller is not an ADMIN")
  @ApiResponse(responseCode = "409", description = "Concurrent modification")
  BookingPolicyDto changeBookingPolicy(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @Valid @RequestBody BookingPolicyDto request) {
    var organization =
        organizationService.changeBookingPolicy(
            organizationId, AuthenticatedUser.idOf(jwt), request.toDomain());
    return BookingPolicyDto.from(organization.getBookingPolicy());
  }
}
