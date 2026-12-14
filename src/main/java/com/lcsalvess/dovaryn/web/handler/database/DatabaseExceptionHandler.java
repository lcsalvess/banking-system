package com.lcsalvess.dovaryn.web.handler.database;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import com.lcsalvess.dovaryn.web.handler.support.ExceptionCauseInspector;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Handles database availability and locking failures.
 *
 * <p>Returns standardized service-unavailable responses without exposing
 * sensitive database or transaction details.
 */
@Component
public class DatabaseExceptionHandler {

  private static final Logger log =
      LoggerFactory.getLogger(DatabaseExceptionHandler.class);

  private final Clock clock;

  public DatabaseExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  /**
   * Handles database availability and transaction creation failures.
   *
   * @param exception the database-related exception
   * @return the standardized service-unavailable response
   */
  public ResponseEntity<ApiErrorResponse> handleDatabaseUnavailable(
      RuntimeException exception) {

    log.error(
        "Database unavailable. exceptionType={}, rootCauseType={}",
        exception.getClass().getSimpleName(),
        ExceptionCauseInspector.rootCauseTypeOf(exception)
    );

    return serviceUnavailableResponse();
  }

  /**
   * Handles failures to acquire a database lock.
   *
   * @param exception the pessimistic locking failure
   * @return the standardized service-unavailable response
   */
  public ResponseEntity<ApiErrorResponse> handlePessimisticLockingFailure(
      PessimisticLockingFailureException exception) {

    log.warn(
        "Could not acquire database lock. exceptionType={}, rootCauseType={}",
        exception.getClass().getSimpleName(),
        ExceptionCauseInspector.rootCauseTypeOf(exception)
    );

    return serviceUnavailableResponse();
  }

  private ResponseEntity<ApiErrorResponse> serviceUnavailableResponse() {
    return ResponseEntity
        .status(HttpStatus.SERVICE_UNAVAILABLE)
        .body(ApiErrorResponse.of(
            clock,
            HttpStatus.SERVICE_UNAVAILABLE.value(),
            ApiErrorMessages.DATABASE_TEMPORARILY_UNAVAILABLE
        ));
  }
}
