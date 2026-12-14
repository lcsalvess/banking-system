package com.lcsalvess.dovaryn.service.audit.recording.event;

import com.lcsalvess.dovaryn.entity.audit.AuditActorType;
import com.lcsalvess.dovaryn.entity.audit.AuditEntityType;
import com.lcsalvess.dovaryn.entity.audit.AuditEventType;
import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import com.lcsalvess.dovaryn.service.audit.recording.policy.AuditHttpOutcomePolicy;
import java.net.InetAddress;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * Builds detached audit records for each kind of recorded event.
 *
 * <p>This class only defines the contents of the records. Pseudonymization,
 * deduplication and persistence are handled by separate collaborators.
 */
public final class AuditEventFactory {

  /**
   * Builds an audit record for a successful login.
   *
   * @param user      the authenticated user
   * @param ipAddress the client IP address associated with the login
   * @return the detached audit record
   */
  public DetachedAuditRecord loginSuccess(User user, InetAddress ipAddress) {
    return DetachedAuditRecord.builder()
        .eventType(AuditEventType.LOGIN_SUCCESS)
        .outcome(AuditOutcome.SUCCESS)
        .actorType(AuditActorType.USER)
        .actorUserId(user.getId())
        .actorUsername(user.getUsername())
        .entityType(AuditEntityType.AUTHENTICATION)
        .entityId(user.getUsername())
        .ipAddress(ipAddress)
        .build();
  }

  /**
   * Builds an audit record for a failed login.
   *
   * @param usernamePseudonym the pseudonym of the attempted username
   * @param ipAddress         the client IP address associated with the login attempt
   * @param reason            the stable reason code for the failure
   * @return the detached audit record
   */
  public DetachedAuditRecord loginFailure(
      String usernamePseudonym,
      InetAddress ipAddress,
      String reason
  ) {
    return DetachedAuditRecord.builder()
        .eventType(AuditEventType.LOGIN_FAILURE)
        .outcome(AuditOutcome.FAILURE)
        .actorType(AuditActorType.ANONYMOUS)
        .entityType(AuditEntityType.AUTHENTICATION)
        .entityId(usernamePseudonym)
        .reason(reason)
        .ipAddress(ipAddress)
        .build();
  }

  /**
   * Builds an audit record for a login attempt blocked by rate limiting.
   *
   * @param usernamePseudonym the pseudonym of the attempted username
   * @param ipAddress         the client IP address associated with the blocked attempt
   * @param scope             the rate-limit scope that triggered the block
   * @return the detached audit record
   */
  public DetachedAuditRecord loginBlocked(
      String usernamePseudonym,
      InetAddress ipAddress,
      RateLimitScope scope
  ) {
    return DetachedAuditRecord.builder()
        .eventType(AuditEventType.LOGIN_BLOCKED)
        .outcome(AuditOutcome.DENIED)
        .actorType(AuditActorType.ANONYMOUS)
        .entityType(AuditEntityType.AUTHENTICATION)
        .entityId(usernamePseudonym)
        .reason("RATE_LIMIT_" + scope.name())
        .ipAddress(ipAddress)
        .httpStatus(HttpStatus.TOO_MANY_REQUESTS.value())
        .build();
  }

  /**
   * The run has no authenticated user, so the actor is SYSTEM.
   *
   * @param referenceDate the reference date of the yield run
   * @param outcome       the audit outcome
   * @param reason        the reason code
   * @return the detached audit record
   */
  public DetachedAuditRecord yieldRun(
      LocalDate referenceDate,
      AuditOutcome outcome,
      String reason
  ) {
    return DetachedAuditRecord.builder()
        .eventType(AuditEventType.YIELD_RUN)
        .outcome(outcome)
        .actorType(AuditActorType.SYSTEM)
        .entityType(AuditEntityType.YIELD_RUN)
        .entityId(referenceDate.toString())
        .reason(reason)
        .build();
  }

  /**
   * Builds the record of a completed HTTP request.
   *
   * @param actor         the authenticated user, or {@code null}
   * @param method        the HTTP method
   * @param path          the request path
   * @param ipAddress     the client IP address
   * @param httpStatus    the HTTP response status
   * @param reason        the resolved failure reason
   * @param correlationId the request correlation identifier
   * @return the detached audit record
   */
  public DetachedAuditRecord httpRequestCompleted(
      User actor,
      String method,
      String path,
      InetAddress ipAddress,
      int httpStatus,
      String reason,
      UUID correlationId
  ) {
    DetachedAuditRecordBuilder builder = DetachedAuditRecord.builder()
        .eventType(AuditEventType.HTTP_REQUEST_COMPLETED)
        .outcome(AuditHttpOutcomePolicy.outcomeOf(httpStatus))
        .actorType(
            actor != null
                ? AuditActorType.USER
                : AuditActorType.ANONYMOUS
        )
        .entityType(AuditEntityType.ENDPOINT)
        .entityId(method + " " + path)
        .reason(reason)
        .ipAddress(ipAddress)
        .httpStatus(httpStatus)
        .correlationId(correlationId);

    if (actor != null) {
      builder
          .actorUserId(actor.getId())
          .actorUsername(actor.getUsername());
    }

    return builder.build();
  }
}
