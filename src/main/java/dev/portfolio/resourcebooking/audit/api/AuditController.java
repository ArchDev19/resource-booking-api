package dev.portfolio.resourcebooking.audit.api;

import dev.portfolio.resourcebooking.audit.application.AuditEntry;
import dev.portfolio.resourcebooking.audit.application.AuditFilter;
import dev.portfolio.resourcebooking.audit.application.AuditQueryService;
import dev.portfolio.resourcebooking.shared.openapi.OpenApiConfig;
import dev.portfolio.resourcebooking.shared.security.AuthenticatedUser;
import dev.portfolio.resourcebooking.shared.web.PageResponse;
import dev.portfolio.resourcebooking.shared.web.Paging;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/audit-events")
@Tag(name = "Audit", description = "Append-only history of every change (ADMIN)")
@SecurityRequirement(name = OpenApiConfig.BEARER_AUTH)
class AuditController {

  private final AuditQueryService auditQueryService;

  AuditController(AuditQueryService auditQueryService) {
    this.auditQueryService = auditQueryService;
  }

  @GetMapping
  @Operation(
      summary = "Search the audit trail (ADMIN), newest first",
      description =
          "Filter by entity (e.g. entityType=booking&entityId=...), actor, action"
              + " (e.g. booking.cancelled) and time window.")
  PageResponse<AuditEntry> search(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID organizationId,
      @RequestParam(required = false) @Size(max = 30) String entityType,
      @RequestParam(required = false) UUID entityId,
      @RequestParam(required = false) UUID actorId,
      @RequestParam(required = false) @Size(max = 50) String action,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          OffsetDateTime from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          OffsetDateTime to,
      @RequestParam(defaultValue = "0") @Min(0) int page,
      @RequestParam(defaultValue = "" + Paging.DEFAULT_SIZE) @Min(1) @Max(Paging.MAX_SIZE)
          int size) {
    var filter =
        new AuditFilter(
            entityType,
            entityId,
            actorId,
            action,
            from == null ? null : from.toInstant(),
            to == null ? null : to.toInstant());
    return PageResponse.from(
        auditQueryService.search(
            organizationId, AuthenticatedUser.idOf(jwt), filter, PageRequest.of(page, size)),
        entry -> entry);
  }
}
