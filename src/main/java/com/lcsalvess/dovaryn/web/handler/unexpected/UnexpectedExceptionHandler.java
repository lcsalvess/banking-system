package com.lcsalvess.dovaryn.web.handler.unexpected;

import com.lcsalvess.dovaryn.dto.response.exception.ApiErrorResponse;
import com.lcsalvess.dovaryn.exception.messages.ApiErrorMessages;
import com.lcsalvess.dovaryn.web.handler.support.ExceptionCauseInspector;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * Handles unexpected exceptions that are not covered by specific handlers.
 *
 * <p>Returns a standardized internal-server-error response while logging
 * only exception types, avoiding exposure of potentially sensitive details.
 */
@Component
public class UnexpectedExceptionHandler {

  private static final Logger log =
      LoggerFactory.getLogger(UnexpectedExceptionHandler.class);

  private final Clock clock;

  public UnexpectedExceptionHandler(Clock clock) {
    this.clock = clock;
  }

  /**
   * Handles unexpected exceptions during request processing.
   *
   * @param exception the unexpected exception
   * @return the standardized internal-server-error response
   */
  public ResponseEntity<ApiErrorResponse> handleUnexpectedException(
      Exception exception) {

    log.error(
        "Unexpected error while processing request. exceptionType={}, rootCauseType={}",
        exception.getClass().getSimpleName(),
        ExceptionCauseInspector.rootCauseTypeOf(exception)
    );

    return ResponseEntity
        .status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(ApiErrorResponse.of(
            clock,
            HttpStatus.INTERNAL_SERVER_ERROR.value(),
            ApiErrorMessages.INTERNAL_SERVER_ERROR
        ));
  }
}
