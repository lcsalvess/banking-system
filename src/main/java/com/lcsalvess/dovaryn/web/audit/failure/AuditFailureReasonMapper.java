package com.lcsalvess.dovaryn.web.audit.failure;

import com.lcsalvess.dovaryn.exception.address.AddressProviderUnavailableException;
import com.lcsalvess.dovaryn.exception.base.BusinessException;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.transaction.CannotCreateTransactionException;

/**
 * Maps failed HTTP outcomes to stable reason codes for the audit trail.
 *
 * <p>Exception messages and internal class names are never persisted.
 */
public final class AuditFailureReasonMapper {

  private static final String INTERNAL_ERROR = "INTERNAL_ERROR";

  private static final int TOO_MANY_REQUESTS = 429;

  private static final Pattern CAMEL_BOUNDARY =
      Pattern.compile("(?<=[a-z0-9])(?=[A-Z])");

  private AuditFailureReasonMapper() {
  }

  /**
   * Maps known HTTP outcomes to stable reason codes.
   * Business exceptions retain their specific codes.
   *
   * @param httpStatus the HTTP status of the response
   * @param failure    the exception observed for the request, or {@code null}
   * @return the reason code, or {@code null} when the audit recorder should
   * apply its generic code for the status
   */
  public static String reasonOf(int httpStatus, Throwable failure) {
    if (httpStatus == HttpServletResponse.SC_UNAUTHORIZED) {
      return "UNAUTHORIZED";
    }

    if (httpStatus == HttpServletResponse.SC_FORBIDDEN) {
      return "FORBIDDEN";
    }

    if (httpStatus == TOO_MANY_REQUESTS) {
      return "RATE_LIMIT_EXCEEDED";
    }

    String knownReason = knownReasonOf(failure);

    if (knownReason != null) {
      return knownReason;
    }

    /*
     * Preserve a specific internal failure code for server errors.
     * Unknown client errors use the generic code from AuditTrailRecorder.
     */
    return httpStatus >= 500 && failure != null ? INTERNAL_ERROR : null;
  }

  /**
   * Converts known exception types into stable reason codes.
   *
   * @return the reason code, or {@code null} when the type is not recognized
   */
  private static String knownReasonOf(Throwable failure) {
    if (failure instanceof BusinessException) {
      return businessReasonOf(failure);
    }

    if (failure instanceof DataIntegrityViolationException) {
      return "DATA_INTEGRITY_VIOLATION";
    }

    if (failure instanceof PessimisticLockingFailureException) {
      return "DATABASE_LOCK_FAILURE";
    }

    if (failure instanceof QueryTimeoutException) {
      return "DATABASE_QUERY_TIMEOUT";
    }

    if (failure instanceof DataAccessResourceFailureException
        || failure instanceof CannotCreateTransactionException) {
      return "DATABASE_UNAVAILABLE";
    }

    if (failure instanceof AddressProviderUnavailableException) {
      return "EXTERNAL_PROVIDER_UNAVAILABLE";
    }

    return null;
  }

  private static String businessReasonOf(Throwable failure) {
    String name = failure.getClass().getSimpleName();

    if (name.endsWith("Exception")) {
      name = name.substring(
          0,
          name.length() - "Exception".length()
      );
    }

    String code = CAMEL_BOUNDARY.matcher(name)
        .replaceAll("_")
        .toUpperCase(Locale.ROOT);

    return code.isEmpty() ? INTERNAL_ERROR : code;
  }
}
