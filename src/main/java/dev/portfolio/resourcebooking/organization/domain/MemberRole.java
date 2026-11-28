package dev.portfolio.resourcebooking.organization.domain;

/**
 * Role of a user inside one organization. Roles are hierarchical: each role can do everything the
 * roles below it can.
 *
 * <ul>
 *   <li>{@link #MEMBER}: sees the organization and its resources, books for themselves.
 *   <li>{@link #MANAGER}: also sees the member list and manages resources and bookings.
 *   <li>{@link #ADMIN}: also manages members, roles and the booking policy.
 * </ul>
 *
 * <p>The rank is explicit instead of relying on {@link #ordinal()}, so reordering the constants can
 * never silently change permissions.
 */
public enum MemberRole {
  MEMBER(1),
  MANAGER(2),
  ADMIN(3);

  private final int rank;

  MemberRole(int rank) {
    this.rank = rank;
  }

  /** {@code true} if a member with this role may do what {@code required} allows. */
  public boolean includes(MemberRole required) {
    return rank >= required.rank;
  }
}
