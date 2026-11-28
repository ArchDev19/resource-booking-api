package dev.portfolio.resourcebooking.organization.api;

import dev.portfolio.resourcebooking.organization.application.Member;
import dev.portfolio.resourcebooking.organization.domain.BookingPolicy;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import dev.portfolio.resourcebooking.organization.domain.Organization;
import dev.portfolio.resourcebooking.organization.domain.OrganizationMembership;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/**
 * Request and response contracts of the organization API. Validation bounds come from {@link
 * BookingPolicy}, so the domain, the API validation and the OpenAPI contract share one source.
 */
final class OrganizationDtos {

  private OrganizationDtos() {}

  record CreateOrganizationRequest(
      @NotBlank @Size(max = 100) @Schema(example = "Acme Labs") String name,
      @NotBlank
          @Size(min = 3, max = 50)
          @Schema(
              example = "acme-labs",
              description = "Unique. Lowercase letters, digits and inner hyphens.")
          String slug) {}

  record BookingPolicyDto(
      @NotNull
          @Min(BookingPolicy.MIN_BOOKING_MINUTES)
          @Max(BookingPolicy.ONE_WEEK_MINUTES)
          @Schema(example = "480", description = "Longest allowed booking, in minutes")
          Integer maxBookingMinutes,
      @NotNull
          @Min(0)
          @Max(BookingPolicy.ONE_WEEK_MINUTES)
          @Schema(example = "0", description = "Minimum notice before a booking starts, in minutes")
          Integer minNoticeMinutes,
      @NotNull
          @Min(1)
          @Max(BookingPolicy.MAX_ADVANCE_DAYS_LIMIT)
          @Schema(example = "90", description = "How many days ahead a booking may start")
          Integer maxAdvanceDays,
      @NotNull
          @Min(0)
          @Max(BookingPolicy.ONE_WEEK_MINUTES)
          @Schema(example = "60", description = "Latest cancellation before the start, in minutes")
          Integer cancellationNoticeMinutes) {

    static BookingPolicyDto from(BookingPolicy policy) {
      return new BookingPolicyDto(
          policy.maxBookingMinutes(),
          policy.minNoticeMinutes(),
          policy.maxAdvanceDays(),
          policy.cancellationNoticeMinutes());
    }

    BookingPolicy toDomain() {
      return new BookingPolicy(
          maxBookingMinutes, minNoticeMinutes, maxAdvanceDays, cancellationNoticeMinutes);
    }
  }

  record OrganizationResponse(
      UUID id, String name, String slug, BookingPolicyDto bookingPolicy, Instant createdAt) {

    static OrganizationResponse from(Organization organization) {
      return new OrganizationResponse(
          organization.getId(),
          organization.getName(),
          organization.getSlug(),
          BookingPolicyDto.from(organization.getBookingPolicy()),
          organization.getCreatedAt());
    }
  }

  record OrganizationSummaryResponse(UUID id, String name, String slug, MemberRole myRole) {

    static OrganizationSummaryResponse from(OrganizationMembership entry) {
      Organization organization = entry.organization();
      return new OrganizationSummaryResponse(
          organization.getId(), organization.getName(), organization.getSlug(), entry.role());
    }
  }

  record AddMemberRequest(
      @NotBlank @Email @Size(max = 254) @Schema(example = "bruno.diaz@acme.test") String email,
      @NotNull @Schema(example = "MEMBER") MemberRole role) {}

  record ChangeRoleRequest(@NotNull @Schema(example = "MANAGER") MemberRole role) {}

  record MemberResponse(
      UUID userId, String email, String displayName, MemberRole role, Instant joinedAt) {

    static MemberResponse from(Member member) {
      return new MemberResponse(
          member.userId(), member.email(), member.displayName(), member.role(), member.joinedAt());
    }
  }
}
