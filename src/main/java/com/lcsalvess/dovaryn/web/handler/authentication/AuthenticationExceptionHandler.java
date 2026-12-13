package com.lcsalvess.dovaryn.web.handler.authentication;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import com.lcsalvess.dovaryn.exception.security.RateLimitExceededException;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionException;

/**
 * Handles authentication and rate-limiting failures.
 *
 * <p>Translates authentication failures into standardized API responses
 * without exposing sensitive internal details.
 */
@Component
public class AuthenticationExceptionHandler {

  private static final Logger log =
      LoggerFactory.getLogger(AuthenticationExceptionHandler.class);

  private final Clock clock;

  public AuthenticationExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  /**
   * Handles authentication failures caused by invalid credentials.
   *
   * @return the standardized unauthorized error response
   */
  public ApiErrorResponse handleBadCredentials() {
    log.warn("Authentication failed: invalid credentials.");

    return ApiErrorResponse.of(
        clock,
        HttpStatus.UNAUTHORIZED.value(),
        ApiErrorMessages.INVALID_CREDENTIALS
    );
  }

  /**
   * Handles internal authentication processing failures.
   *
   * <p>Database failures are reported as service unavailable rather than
   * as invalid credentials.
   *
   * @param exception the authentication service exception
   * @return the standardized error response with the appropriate HTTP status
   */
  public ResponseEntity<ApiErrorResponse> handleAuthenticationServiceException(
      AuthenticationServiceException exception) {

    if (isDatabaseFailure(exception)) {
      log.error(
          "Authentication unavailable: database failure. "
              + "exceptionType={}, rootCauseType={}",
          exception.getClass().getSimpleName(),
          rootCauseTypeOf(exception)
      );

      return ResponseEntity
          .status(HttpStatus.SERVICE_UNAVAILABLE)
          .body(ApiErrorResponse.of(
              clock,
              HttpStatus.SERVICE_UNAVAILABLE.value(),
              ApiErrorMessages.DATABASE_TEMPORARILY_UNAVAILABLE
          ));
    }

    log.error(
        "Authentication failed due to an internal error. "
            + "exceptionType={}, rootCauseType={}",
        exception.getClass().getSimpleName(),
        rootCauseTypeOf(exception)
    );

    return ResponseEntity
        .status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(ApiErrorResponse.of(
            clock,
            HttpStatus.INTERNAL_SERVER_ERROR.value(),
            ApiErrorMessages.INTERNAL_SERVER_ERROR
        ));
  }

  /**
   * Handles authentication failures that are not invalid credentials
   * or internal authentication service failures.
   *
   * @param exception the authentication exception
   * @return the standardized unauthorized error response
   */
  public ApiErrorResponse handleAuthenticationException(
      AuthenticationException exception) {

    log.warn(
        "Authentication failed: exceptionType={}",
        exception.getClass().getSimpleName()
    );

    return ApiErrorResponse.of(
        clock,
        HttpStatus.UNAUTHORIZED.value(),
        ApiErrorMessages.AUTHENTICATION_FAILED
    );
  }

  /**
   * Handles requests rejected because the configured rate limit was exceeded.
   *
   * <p>Includes the retry interval in the {@code Retry-After} response header.
   *
   * @param exception the rate limit exception containing the retry interval
   * @return the standardized too-many-requests error response
   */
  public ResponseEntity<ApiErrorResponse> handleRateLimitExceeded(
      RateLimitExceededException exception) {

    return ResponseEntity
        .status(HttpStatus.TOO_MANY_REQUESTS)
        .header(
            HttpHeaders.RETRY_AFTER,
            Long.toString(exception.getRetryAfterSeconds())
        )
        .body(ApiErrorResponse.of(
            clock,
            HttpStatus.TOO_MANY_REQUESTS.value(),
            exception.getMessage()
        ));
  }

  private static boolean isDatabaseFailure(Throwable throwable) {
    for (Throwable cause = throwable;
         cause != null;
         cause = cause.getCause()) {

      if (cause instanceof DataAccessException
          || cause instanceof TransactionException) {
        return true;
      }
    }

    return false;
  }

  private static String rootCauseTypeOf(Throwable throwable) {
    Throwable rootCause = NestedExceptionUtils.getRootCause(throwable);

    return rootCause == null
        ? "none"
        : rootCause.getClass().getSimpleName();
  }
}
