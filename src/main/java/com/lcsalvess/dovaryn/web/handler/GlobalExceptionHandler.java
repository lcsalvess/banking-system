package com.lcsalvess.dovaryn.web.handler;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.address.AddressProviderUnavailableException;
import com.lcsalvess.dovaryn.exception.base.BusinessException;
import com.lcsalvess.dovaryn.exception.security.RateLimitExceededException;
import com.lcsalvess.dovaryn.web.handler.authentication.AuthenticationExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.authorization.AuthorizationExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.business.BusinessExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.database.DataIntegrityExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.database.DatabaseExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.infrastructure.InfrastructureExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.support.AbstractRequestExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.unexpected.UnexpectedExceptionHandler;
import com.lcsalvess.dovaryn.web.handler.validation.ValidationExceptionHandler;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Handles application exceptions and converts them into standardized API error responses.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends AbstractRequestExceptionHandler {

  private final ValidationExceptionHandler validationExceptionHandler;
  private final AuthenticationExceptionHandler authenticationExceptionHandler;
  private final AuthorizationExceptionHandler authorizationExceptionHandler;
  private final BusinessExceptionHandler businessExceptionHandler;
  private final DataIntegrityExceptionHandler dataIntegrityExceptionHandler;
  private final DatabaseExceptionHandler databaseExceptionHandler;
  private final InfrastructureExceptionHandler infrastructureExceptionHandler;
  private final UnexpectedExceptionHandler unexpectedExceptionHandler;

  public GlobalExceptionHandler(
      Clock clock,
      ValidationExceptionHandler validationExceptionHandler,
      AuthenticationExceptionHandler authenticationExceptionHandler,
      AuthorizationExceptionHandler authorizationExceptionHandler,
      BusinessExceptionHandler businessExceptionHandler,
      DataIntegrityExceptionHandler dataIntegrityExceptionHandler,
      DatabaseExceptionHandler databaseExceptionHandler,
      InfrastructureExceptionHandler infrastructureExceptionHandler,
      UnexpectedExceptionHandler unexpectedExceptionHandler
  ) {
    super(clock, validationExceptionHandler);

    this.validationExceptionHandler = validationExceptionHandler;
    this.authenticationExceptionHandler = authenticationExceptionHandler;
    this.authorizationExceptionHandler = authorizationExceptionHandler;
    this.businessExceptionHandler = businessExceptionHandler;
    this.dataIntegrityExceptionHandler = dataIntegrityExceptionHandler;
    this.databaseExceptionHandler = databaseExceptionHandler;
    this.infrastructureExceptionHandler = infrastructureExceptionHandler;
    this.unexpectedExceptionHandler = unexpectedExceptionHandler;
  }

  // -------------- AUTHENTICATION ---------

  /**
   * Handles authentication failures caused by invalid credentials.
   *
   * @return the standardized unauthorized error response
   */
  @ExceptionHandler(BadCredentialsException.class)
  @ResponseStatus(HttpStatus.UNAUTHORIZED)
  public ApiErrorResponse handleBadCredentials() {
    return authenticationExceptionHandler.handleBadCredentials();
  }

  /**
   * Handles internal authentication processing failures, such as database
   * outages during login.
   *
   * @param exception the authentication service exception
   * @return the standardized error response with the appropriate HTTP status
   */
  @ExceptionHandler(AuthenticationServiceException.class)
  public ResponseEntity<ApiErrorResponse> handleAuthenticationServiceException(
      AuthenticationServiceException exception) {

    return authenticationExceptionHandler
        .handleAuthenticationServiceException(exception);
  }

  /**
   * Handles authentication failures that cannot be classified as invalid
   * credentials or internal authentication service failures.
   *
   * @param exception the authentication exception
   * @return the standardized unauthorized error response
   */
  @ExceptionHandler(AuthenticationException.class)
  @ResponseStatus(HttpStatus.UNAUTHORIZED)
  public ApiErrorResponse handleAuthenticationException(
      AuthenticationException exception) {

    return authenticationExceptionHandler
        .handleAuthenticationException(exception);
  }

  /**
   * Handles requests rejected because the configured rate limit was exceeded.
   *
   * <p>Includes the retry interval in the {@code Retry-After} response header.
   *
   * @param exception the rate limit exception containing the retry interval
   * @return the standardized too-many-requests error response
   */
  @ExceptionHandler(RateLimitExceededException.class)
  public ResponseEntity<ApiErrorResponse> handleRateLimitExceeded(
      RateLimitExceededException exception) {

    return authenticationExceptionHandler.handleRateLimitExceeded(exception);
  }

  // -------------- AUTHORIZATION ---------

  /**
   * Handles authorization failures when the authenticated user lacks
   * the required permissions.
   *
   * @return the standardized forbidden error response
   */
  @ExceptionHandler(AccessDeniedException.class)
  @ResponseStatus(HttpStatus.FORBIDDEN)
  public ApiErrorResponse handleAuthorizationDenied() {
    return authorizationExceptionHandler.handleAuthorizationDenied();
  }

  // -------------- BUSINESS RULES ---------

  /**
   * Handles application-specific business exceptions.
   *
   * <p>Preserves the HTTP status and error message defined by the exception.
   *
   * @param exception the business exception containing the response details
   * @return the standardized error response
   */
  @ExceptionHandler(BusinessException.class)
  public ResponseEntity<ApiErrorResponse> handleBusinessException(
      BusinessException exception) {

    return businessExceptionHandler.handleBusinessException(exception);
  }

  // -------------- DATA INTEGRITY ---------

  /**
   * Handles database integrity violations and translates known constraints
   * into business errors.
   *
   * <p>Returns HTTP 409 for recognized constraint violations and HTTP 500
   * for unexpected integrity failures.
   *
   * @param exception the database integrity violation
   * @return the standardized error response
   */
  @ExceptionHandler(DataIntegrityViolationException.class)
  public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(
      DataIntegrityViolationException exception) {

    return dataIntegrityExceptionHandler
        .handleDataIntegrityViolation(exception);
  }

  // -------------- VALIDATION ---------

  /**
   * Handles validation failures raised by Jakarta Bean Validation.
   *
   * @param exception the constraint violation exception
   * @return the standardized bad-request response containing field errors
   */
  @ExceptionHandler(ConstraintViolationException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public ApiErrorResponse handleConstraintViolation(
      ConstraintViolationException exception) {

    return validationExceptionHandler.handleConstraintViolation(exception);
  }

  // -------------- INFRASTRUCTURE ---------

  /**
   * Handles failures caused by the unavailability of the external address provider.
   *
   * @param exception the address provider availability exception
   * @return the standardized service-unavailable error response
   */
  @ExceptionHandler(AddressProviderUnavailableException.class)
  public ResponseEntity<ApiErrorResponse> handleAddressProviderUnavailable(
      AddressProviderUnavailableException exception) {

    return infrastructureExceptionHandler
        .handleAddressProviderUnavailable(exception);
  }

  // -------------- DATABASE AVAILABILITY ---------

  /**
   * Handles database connectivity and resource availability failures.
   *
   * @param exception the exception describing the database failure
   * @return the standardized service-unavailable error response
   */
  @ExceptionHandler({
      DataAccessResourceFailureException.class,
      QueryTimeoutException.class,
      CannotCreateTransactionException.class
  })
  public ResponseEntity<ApiErrorResponse> handleDatabaseUnavailable(
      RuntimeException exception) {

    return databaseExceptionHandler.handleDatabaseUnavailable(exception);
  }

  /**
   * Handles failures when acquiring pessimistic database locks.
   *
   * @param exception the exception describing the locking failure
   * @return the standardized service-unavailable error response
   */
  @ExceptionHandler(PessimisticLockingFailureException.class)
  public ResponseEntity<ApiErrorResponse> handlePessimisticLockingFailure(
      PessimisticLockingFailureException exception) {

    return databaseExceptionHandler
        .handlePessimisticLockingFailure(exception);
  }

  // -------------- UNEXPECTED EXCEPTIONS ---------

  /**
   * Handles unexpected exceptions not covered by more specific exception handlers.
   *
   * @param exception the unexpected exception
   * @return the standardized internal-server-error response
   */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
      Exception exception) {

    return unexpectedExceptionHandler.handleUnexpectedException(exception);
  }
}
