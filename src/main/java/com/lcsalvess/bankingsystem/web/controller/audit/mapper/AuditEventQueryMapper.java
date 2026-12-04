package com.lcsalvess.bankingsystem.web.controller.audit.mapper;

import com.lcsalvess.bankingsystem.dto.request.audit.AuditEventQueryRequestDto;
import com.lcsalvess.bankingsystem.service.audit.contract.AuditEventQueryFilter;

/**
 * Maps audit event query request DTOs to service contracts.
 */
public final class AuditEventQueryMapper {

  private AuditEventQueryMapper() {
  }

  /**
   * Converts an HTTP query request into the corresponding service filter.
   *
   * @param request the audit event query request
   * @return the service filter containing the requested criteria
   */
  public static AuditEventQueryFilter toFilter(
      AuditEventQueryRequestDto request
  ) {
    return new AuditEventQueryFilter(
        request.startDate(),
        request.endDate(),
        request.eventType(),
        request.outcome(),
        request.actorUserId(),
        request.actorUsername(),
        request.entityType(),
        request.entityId()
    );
  }
}
