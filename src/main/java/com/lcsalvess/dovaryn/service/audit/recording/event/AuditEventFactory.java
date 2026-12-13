package com.lcsalvess.dovaryn.service.audit.recording.event;

import com.lcsalvess.dovaryn.entity.audit.AuditActorType;
import com.lcsalvess.dovaryn.entity.audit.AuditEntityType;
import com.lcsalvess.dovaryn.entity.audit.AuditEventType;
import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import com.lcsalvess.dovaryn.entity.user.User;
import com.lcsalvess.dovaryn.exception.security.RateLimitScope;
import java.net.InetAddress;
import java.time.LocalDate;
import java.util.UUID;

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
    return new DetachedAuditRecord(
        AuditEventType.LOGIN_SUCCESS,
        AuditOutcome.SUCCESS,
        AuditActorType.USER,
        user.getId(),
        user.getUsername(),
        AuditEntityType.AUTHENTICATION,
        user.getUsername(),
        null,
        ipAddress,
        null,
        null
    );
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
    return new DetachedAuditRecord(
        AuditEventType.LOGIN_FAILURE,
        AuditOutcome.FAILURE,
        AuditActorType.ANONYMOUS,
        null,
        null,
        AuditEntityType.AUTHENTICATION,
        usernamePseudonym,
        reason,
        ipAddress,
        null,
        null
    );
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
    return new DetachedAuditRecord(
        AuditEventType.LOGIN_BLOCKED,
        AuditOutcome.DENIED,
        AuditActorType.ANONYMOUS,
        null,
        null,
        AuditEntityType.AUTHENTICATION,
        usernamePseudonym,
        "RATE_LIMIT_" + scope.name(),
        ipAddress,
        429,
        null
    );
  }

  /**
   * The run has no authenticated user, so the actor is SYSTEM.
   */
  public DetachedAuditRecord yieldRun(
      LocalDate referenceDate,
      AuditOutcome outcome,
      String reason
  ) {
    return new DetachedAuditRecord(
        AuditEventType.YIELD_RUN,
        outcome,
        AuditActorType.SYSTEM,
        null,
        null,
        AuditEntityType.YIELD_RUN,
        referenceDate.toString(),
        reason,
        null,
        null,
        null
    );
  }

  /**
   * Builds the record of a completed HTTP request.
   *
   * @param reason the reason resolved by {@link #httpReasonOf}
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
    return new DetachedAuditRecord(
        AuditEventType.HTTP_REQUEST_COMPLETED,
        outcomeOf(httpStatus),
        actor != null
            ? AuditActorType.USER
            : AuditActorType.ANONYMOUS,
        actor != null ? actor.getId() : null,
        actor != null ? actor.getUsername() : null,
        AuditEntityType.ENDPOINT,
        method + " " + path,
        reason,
        ipAddress,
        httpStatus,
        correlationId
    );
  }

  /**
   * Resolves the reason stored for an HTTP outcome: none for successes,
   * the supplied failure reason when present, and a generic code otherwise.
   */
  public static String httpReasonOf(int httpStatus, String failureReason) {
    if (httpStatus >= 200 && httpStatus < 400) {
      return null;
    }

    if (failureReason != null && !failureReason.isBlank()) {
      return failureReason;
    }

    return switch (httpStatus) {
      case 401 -> "UNAUTHORIZED";
      case 403 -> "FORBIDDEN";
      case 429 -> "RATE_LIMIT_EXCEEDED";
      default -> {
        if (httpStatus >= 500) {
          yield "HTTP_SERVER_ERROR";
        }

        if (httpStatus >= 400) {
          yield "HTTP_CLIENT_ERROR";
        }

        yield "HTTP_UNEXPECTED_STATUS";
      }
    };
  }

  private static AuditOutcome outcomeOf(int httpStatus) {
    if (httpStatus >= 200 && httpStatus < 400) {
      return AuditOutcome.SUCCESS;
    }

    if (httpStatus == 401
        || httpStatus == 403
        || httpStatus == 429) {
      return AuditOutcome.DENIED;
    }

    return AuditOutcome.FAILURE;
  }
}
