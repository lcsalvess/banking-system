package com.lcsalvess.dovaryn.exception.base;

import java.util.Objects;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;

/**
 * Base exception for business rule violations with an associated HTTP status
 * and a stable audit reason code.
 */
public abstract class BusinessException extends RuntimeException {

  private static final Pattern AUDIT_REASON_CODE_PATTERN =
      Pattern.compile("[A-Z][A-Z0-9_]{0,59}");

  private final HttpStatus status;
  private final String auditReasonCode;

  private record ValidatedMetadata(
      HttpStatus status,
      String auditReasonCode
  ) {
  }

  protected BusinessException(
      String message,
      HttpStatus status,
      String auditReasonCode
  ) {
    this(message, validateMetadata(status, auditReasonCode));
  }

  protected BusinessException(
      String message,
      HttpStatus status,
      String auditReasonCode,
      Throwable cause
  ) {
    this(message, validateMetadata(status, auditReasonCode), cause);
  }

  private BusinessException(
      String message,
      ValidatedMetadata metadata
  ) {
    super(message);
    this.status = metadata.status();
    this.auditReasonCode = metadata.auditReasonCode();
  }

  private BusinessException(
      String message,
      ValidatedMetadata metadata,
      Throwable cause
  ) {
    super(message, cause);
    this.status = metadata.status();
    this.auditReasonCode = metadata.auditReasonCode();
  }

  /**
   * Returns the HTTP status associated with this business exception.
   *
   * @return the HTTP status
   */
  public HttpStatus getStatus() {
    return status;
  }

  /**
   * Returns the stable audit reason code associated with this exception.
   *
   * @return the audit reason code
   */
  public String getAuditReasonCode() {
    return auditReasonCode;
  }

  private static ValidatedMetadata validateMetadata(
      HttpStatus status,
      String auditReasonCode
  ) {
    return new ValidatedMetadata(
        Objects.requireNonNull(status, "status"),
        validateAuditReasonCode(auditReasonCode)
    );
  }

  private static String validateAuditReasonCode(String auditReasonCode) {
    Objects.requireNonNull(auditReasonCode, "auditReasonCode");

    if (!AUDIT_REASON_CODE_PATTERN.matcher(auditReasonCode).matches()) {
      throw new IllegalArgumentException("Invalid audit reason code");
    }

    return auditReasonCode;
  }
}
