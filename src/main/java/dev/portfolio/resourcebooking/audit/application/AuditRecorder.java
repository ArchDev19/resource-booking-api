package dev.portfolio.resourcebooking.audit.application;

import dev.portfolio.resourcebooking.audit.persistence.AuditStore;
import dev.portfolio.resourcebooking.shared.audit.AuditEvent;
import dev.portfolio.resourcebooking.shared.web.CorrelationIdFilter;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.slf4j.MDC;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores every {@link AuditEvent} that a use case publishes.
 *
 * <ul>
 *   <li>A plain, synchronous {@link EventListener}: the row is written <b>inside the publisher's
 *       transaction</b>. The change and its audit entry commit together or not at all. An {@code
 *       AFTER_COMMIT} listener could lose entries if the process died between the two commits.
 *   <li>{@link Propagation#MANDATORY}: publishing outside a transaction fails loudly instead of
 *       writing an audit row for a change that may never commit.
 *   <li>The request id from the logs is stored too, so an audit entry can be traced to its log
 *       lines.
 * </ul>
 */
@Component
class AuditRecorder {

  private final AuditStore store;
  private final Clock clock;

  AuditRecorder(AuditStore store, Clock clock) {
    this.store = store;
    this.clock = clock;
  }

  @EventListener
  @Transactional(propagation = Propagation.MANDATORY)
  public void record(AuditEvent event) {
    store.insert(
        event,
        clock.instant().truncatedTo(ChronoUnit.MICROS),
        MDC.get(CorrelationIdFilter.MDC_KEY));
  }
}
