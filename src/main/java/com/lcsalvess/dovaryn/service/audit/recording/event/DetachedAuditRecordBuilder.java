package com.lcsalvess.dovaryn.service.audit.recording.event;

import com.lcsalvess.dovaryn.entity.audit.AuditActorType;
import com.lcsalvess.dovaryn.entity.audit.AuditEntityType;
import com.lcsalvess.dovaryn.entity.audit.AuditEventType;
import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import java.net.InetAddress;
import java.util.UUID;

/**
 * Builder for constructing detached audit records using named fields.
 */
public final class DetachedAuditRecordBuilder {

  private AuditEventType eventType;
  private AuditOutcome outcome;
  private AuditActorType actorType;
  private Long actorUserId;
  private String actorUsername;
  private AuditEntityType entityType;
  private String entityId;
  private String reason;
  private InetAddress ipAddress;
  private Integer httpStatus;
  private UUID correlationId;

  DetachedAuditRecordBuilder() {
  }

  /**
   * Sets the event type.
   *
   * @param eventType the audit event type
   * @return this builder
   */
  public DetachedAuditRecordBuilder eventType(AuditEventType eventType) {
    this.eventType = eventType;
    return this;
  }

  /**
   * Sets the outcome.
   *
   * @param outcome the audit outcome
   * @return this builder
   */
  public DetachedAuditRecordBuilder outcome(AuditOutcome outcome) {
    this.outcome = outcome;
    return this;
  }

  /**
   * Sets the actor type.
   *
   * @param actorType the actor type
   * @return this builder
   */
  public DetachedAuditRecordBuilder actorType(AuditActorType actorType) {
    this.actorType = actorType;
    return this;
  }

  /**
   * Sets the actor user identifier.
   *
   * @param actorUserId the user identifier
   * @return this builder
   */
  public DetachedAuditRecordBuilder actorUserId(Long actorUserId) {
    this.actorUserId = actorUserId;
    return this;
  }

  /**
   * Sets the actor username.
   *
   * @param actorUsername the actor username
   * @return this builder
   */
  public DetachedAuditRecordBuilder actorUsername(String actorUsername) {
    this.actorUsername = actorUsername;
    return this;
  }

  /**
   * Sets the entity type.
   *
   * @param entityType the audited entity type
   * @return this builder
   */
  public DetachedAuditRecordBuilder entityType(AuditEntityType entityType) {
    this.entityType = entityType;
    return this;
  }

  /**
   * Sets the entity identifier.
   *
   * @param entityId the entity identifier
   * @return this builder
   */
  public DetachedAuditRecordBuilder entityId(String entityId) {
    this.entityId = entityId;
    return this;
  }

  /**
   * Sets the reason code.
   *
   * @param reason the audit reason code
   * @return this builder
   */
  public DetachedAuditRecordBuilder reason(String reason) {
    this.reason = reason;
    return this;
  }

  /**
   * Sets the IP address.
   *
   * @param ipAddress the client IP address
   * @return this builder
   */
  public DetachedAuditRecordBuilder ipAddress(InetAddress ipAddress) {
    this.ipAddress = ipAddress;
    return this;
  }

  /**
   * Sets the HTTP status.
   *
   * @param httpStatus the HTTP status code
   * @return this builder
   */
  public DetachedAuditRecordBuilder httpStatus(Integer httpStatus) {
    this.httpStatus = httpStatus;
    return this;
  }

  /**
   * Sets the correlation identifier.
   *
   * @param correlationId the request correlation identifier
   * @return this builder
   */
  public DetachedAuditRecordBuilder correlationId(UUID correlationId) {
    this.correlationId = correlationId;
    return this;
  }

  /**
   * Builds the detached audit record.
   *
   * @return the validated audit record
   */
  public DetachedAuditRecord build() {
    return new DetachedAuditRecord(
        eventType,
        outcome,
        actorType,
        actorUserId,
        actorUsername,
        entityType,
        entityId,
        reason,
        ipAddress,
        httpStatus,
        correlationId
    );
  }
}
