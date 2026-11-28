package dev.portfolio.resourcebooking.booking.domain;

/**
 * Lifecycle of a booking.
 *
 * <pre>
 *            request (no approval needed)
 *   ─────────────────────────────────────────► CONFIRMED ──cancel──► CANCELLED
 *   request (needs approval)                       ▲
 *   ────────────► PENDING ──approve────────────────┘
 *                    │ ├──reject──► REJECTED
 *                    │ └──cancel──► CANCELLED
 * </pre>
 *
 * PENDING and CONFIRMED <b>hold</b> the time slot. Holding it while pending means two people cannot
 * both request the same slot and leave a manager to pick one.
 */
public enum BookingStatus {
  PENDING,
  CONFIRMED,
  REJECTED,
  CANCELLED;

  public boolean holdsSlot() {
    return this == PENDING || this == CONFIRMED;
  }
}
