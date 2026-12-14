package com.lcsalvess.dovaryn.service.audit.recording.policy;

import com.lcsalvess.dovaryn.entity.audit.AuditOutcome;
import org.springframework.http.HttpStatus;

/**
 * Defines the audit classification policy for HTTP outcomes.
 *
 * <p>Centralizes HTTP reason resolution, outcome classification and
 * deduplication eligibility to keep audit behavior consistent.
 */
public final class AuditHttpOutcomePolicy {

  private AuditHttpOutcomePolicy() {
  }

  /**
   * Resolves a fixed reason code for known HTTP statuses.
   *
   * @param httpStatus the HTTP response status
   * @return the fixed reason code, or {@code null} when none applies
   */
  public static String fixedFailureReasonOf(int httpStatus) {
    if (httpStatus == HttpStatus.UNAUTHORIZED.value()) {
      return "UNAUTHORIZED";
    }

    if (httpStatus == HttpStatus.FORBIDDEN.value()) {
      return "FORBIDDEN";
    }

    if (httpStatus == HttpStatus.TOO_MANY_REQUESTS.value()) {
      return "RATE_LIMIT_EXCEEDED";
    }

    return null;
  }

  /**
   * Resolves the reason stored for an HTTP outcome.
   *
   * <p>Successful responses have no failure reason. For failed responses,
   * a supplied reason takes precedence over the generic status classification.
   *
   * @param httpStatus    the HTTP response status
   * @param failureReason the resolved failure reason, if available
   * @return the audit reason code, or {@code null} for successful responses
   */
  public static String httpReasonOf(
      int httpStatus,
      String failureReason
  ) {
    if (httpStatus >= 200 && httpStatus < 400) {
      return null;
    }

    if (failureReason != null && !failureReason.isBlank()) {
      return failureReason;
    }

    String fixedReason = fixedFailureReasonOf(httpStatus);

    if (fixedReason != null) {
      return fixedReason;
    }

    if (httpStatus >= 500) {
      return "HTTP_SERVER_ERROR";
    }

    if (httpStatus >= 400) {
      return "HTTP_CLIENT_ERROR";
    }

    return "HTTP_UNEXPECTED_STATUS";
  }

  /**
   * Classifies the outcome of an HTTP response.
   *
   * @param httpStatus the HTTP response status
   * @return the corresponding audit outcome
   */
  public static AuditOutcome outcomeOf(int httpStatus) {
    if (httpStatus >= 200 && httpStatus < 400) {
      return AuditOutcome.SUCCESS;
    }

    if (httpStatus == HttpStatus.UNAUTHORIZED.value()
        || httpStatus == HttpStatus.FORBIDDEN.value()
        || httpStatus == HttpStatus.TOO_MANY_REQUESTS.value()) {
      return AuditOutcome.DENIED;
    }

    return AuditOutcome.FAILURE;
  }

  /**
   * Determines whether an HTTP failure should be deduplicated.
   *
   * <p>Client errors are eligible except for 401, whose failed attempts
   * are already handled by the login audit and rate-limiting flow.
   *
   * @param httpStatus the HTTP response status
   * @return whether the failure is eligible for deduplication
   */
  public static boolean isDeduplicableFailure(int httpStatus) {
    return httpStatus >= 400
        && httpStatus < 500
        && httpStatus != HttpStatus.UNAUTHORIZED.value();
  }
}
