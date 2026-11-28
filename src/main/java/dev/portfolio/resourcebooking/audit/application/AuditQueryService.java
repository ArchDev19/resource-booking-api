package dev.portfolio.resourcebooking.audit.application;

import dev.portfolio.resourcebooking.audit.persistence.AuditStore;
import dev.portfolio.resourcebooking.organization.application.OrganizationAccess;
import dev.portfolio.resourcebooking.organization.domain.MemberRole;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reading the audit trail is an ADMIN-only operation. */
@Service
public class AuditQueryService {

  private final AuditStore store;
  private final OrganizationAccess access;

  AuditQueryService(AuditStore store, OrganizationAccess access) {
    this.store = store;
    this.access = access;
  }

  @Transactional(readOnly = true)
  public Page<AuditEntry> search(
      UUID organizationId, UUID callerId, AuditFilter filter, Pageable pageable) {
    access.require(organizationId, callerId, MemberRole.ADMIN);
    return store.search(organizationId, filter, pageable);
  }
}
